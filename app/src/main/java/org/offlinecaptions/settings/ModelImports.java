package org.offlinecaptions.settings;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.offlinecaptions.R;
import org.offlinecaptions.recognition.models.ModelCatalog;
import org.offlinecaptions.recognition.models.ModelPack;
import org.offlinecaptions.recognition.models.ModelPackStore;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.ZipException;

/** Keeps an import running while the settings activity is recreated. Main-thread API. */
public final class ModelImports {
    private static ModelImports instance;
    private final Context context;
    private final ModelPackStore store;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Set<Runnable> listeners = new HashSet<>();
    private State state = new State(false, 0, 0);

    public record State(boolean busy, int percent, int message) {}

    private ModelImports(Context context) {
        this.context = context.getApplicationContext();
        store = ModelCatalog.open(this.context);
    }

    public static ModelImports get(Context context) {
        if (instance == null) {
            instance = new ModelImports(context);
        }
        return instance;
    }

    public ModelPackStore store() {
        return store;
    }

    public State state() {
        return state;
    }

    public void addListener(Runnable listener) {
        listeners.add(listener);
    }

    public void removeListener(Runnable listener) {
        listeners.remove(listener);
    }

    public void start(Uri uri) {
        if (state.busy()) {
            return;
        }
        update(new State(true, 0, 0));
        new Thread(() -> importFrom(uri), "caption-model-import").start();
    }

    private void importFrom(Uri uri) {
        try (InputStream source = context.getContentResolver().openInputStream(uri)) {
            if (source == null) {
                throw new IOException("The document provider returned no file");
            }
            ModelPack pack = store.importArchive(source, percent ->
                    main.post(() -> update(new State(true, percent, 0))));
            main.post(() -> {
                CaptionSettings.preferences(context).edit().putString(CaptionSettings.MODEL_PACK, pack.id()).apply();
                update(new State(false, 100, R.string.model_imported));
            });
        } catch (ModelPackStore.ImportException error) {
            int message = switch (error.problem) {
                case INVALID_PACKAGE -> R.string.model_invalid;
                case NOT_ENOUGH_SPACE -> R.string.model_no_space;
            };
            finishFailed(message, error);
        } catch (ZipException error) {
            finishFailed(R.string.model_invalid, error);
        } catch (IOException | SecurityException error) {
            finishFailed(R.string.model_import_failed, error);
        }
    }

    private void finishFailed(int message, Exception error) {
        Log.w("TonSentenceModels", "Model import failed", error);
        main.post(() -> update(new State(false, 0, message)));
    }

    private void update(State next) {
        state = next;
        for (Runnable listener : listeners) {
            listener.run();
        }
    }
}
