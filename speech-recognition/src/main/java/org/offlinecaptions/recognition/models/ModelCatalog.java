package org.offlinecaptions.recognition.models;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public final class ModelCatalog {
    private ModelCatalog() {}

    public static ModelPackStore open(Context context) {
        try (InputStream source = context.getAssets().open("model-packs.json")) {
            ByteArrayOutputStream text = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            for (int count; (count = source.read(buffer)) != -1; ) {
                text.write(buffer, 0, count);
            }
            JSONArray catalog = new JSONArray(text.toString(StandardCharsets.UTF_8.name()));
            List<ModelPack> packs = new ArrayList<>();
            for (int i = 0; i < catalog.length(); i++) {
                JSONObject pack = catalog.getJSONObject(i);
                JSONArray files = pack.getJSONArray("assets");
                List<ModelPack.Asset> assets = new ArrayList<>();
                for (int j = 0; j < files.length(); j++) {
                    JSONObject file = files.getJSONObject(j);
                    assets.add(new ModelPack.Asset(file.getString("path"), file.getLong("bytes"),
                            file.getString("sha256")));
                }
                String kindName = pack.optString("kind", ModelPack.PluginKind.SPEECH_RECOGNITION.wireName());
                String engine = pack.getString("engine");
                ModelPack.PluginKind kind;
                if (ModelPack.PluginKind.SPEECH_RECOGNITION.wireName().equals(kindName)
                        && SpeechPluginAdapters.supports(engine)) {
                    kind = ModelPack.PluginKind.SPEECH_RECOGNITION;
                } else if (ModelPack.PluginKind.LLM_POST_PROCESS.wireName().equals(kindName)
                        && "llama-cpp".equals(engine)) {
                    kind = ModelPack.PluginKind.LLM_POST_PROCESS;
                } else {
                    throw new JSONException("Unsupported plugin: " + pack.getString("id"));
                }
                packs.add(new ModelPack(pack.getString("id"), engine,
                        pack.getString("name"), assets, kind,
                        pack.optInt("apiVersion", 1), pack.getString("version")));
            }
            return new ModelPackStore(context.getFilesDir().toPath().resolve("model-packs"), packs);
        } catch (IOException | JSONException error) {
            throw new IllegalStateException("Invalid built-in model catalog", error);
        }
    }
}
