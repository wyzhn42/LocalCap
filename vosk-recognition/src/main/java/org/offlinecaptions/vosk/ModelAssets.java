package org.offlinecaptions.vosk;

import android.content.Context;
import android.util.Log;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

final class ModelAssets {
    private static final String NAME = "vosk-model-small-en-us-0.15";

    private ModelAssets() {}

    static synchronized File install(Context context) throws IOException, InterruptedException {
        checkInterrupted();
        File model = new File(context.getFilesDir(), NAME);
        if (new File(model, ".ready").isFile()) {
            return model;
        }
        File staging = new File(context.getFilesDir(), NAME + ".unpacking");
        deleteTree(staging);
        deleteTree(model);
        makeDirectory(staging);
        try {
            unpack(context, staging);
            checkInterrupted();
            File ready = new File(staging, ".ready");
            if (!ready.createNewFile() || !staging.renameTo(model)) {
                throw new IOException("Could not finalize the English model");
            }
            return model;
        } catch (IOException | InterruptedException e) {
            try {
                deleteTree(staging);
            } catch (IOException cleanupError) {
                e.addSuppressed(cleanupError);
                Log.w("OfflineCaptions", "Could not clear model staging", cleanupError);
            }
            throw e;
        }
    }

    private static void unpack(Context context, File staging) throws IOException, InterruptedException {
        String prefix = NAME + "/";
        String destination = staging.getCanonicalPath() + File.separator;
        try (ZipInputStream zip = new ZipInputStream(
                new BufferedInputStream(context.getAssets().open(NAME + ".zip")))) {
            byte[] buffer = new byte[65536];
            for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                checkInterrupted();
                if (entry.getName().equals(prefix)) {
                    continue;
                }
                if (!entry.getName().startsWith(prefix)) {
                    throw new IOException("Unexpected model archive layout");
                }
                File output = new File(staging, entry.getName().substring(prefix.length()));
                if (!output.getCanonicalPath().startsWith(destination)) {
                    throw new IOException("Invalid model archive path");
                }
                if (entry.isDirectory()) {
                    makeDirectory(output);
                } else {
                    makeDirectory(output.getParentFile());
                    try (BufferedOutputStream stream = new BufferedOutputStream(new FileOutputStream(output))) {
                        for (int count = zip.read(buffer); count != -1; count = zip.read(buffer)) {
                            checkInterrupted();
                            stream.write(buffer, 0, count);
                        }
                    }
                }
            }
        }
        if (!new File(staging, "am/final.mdl").isFile()
                || !new File(staging, "graph/Gr.fst").isFile()) {
            throw new IOException("The English model is incomplete");
        }
    }

    private static void checkInterrupted() throws InterruptedException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException();
        }
    }

    private static void makeDirectory(File path) throws IOException {
        if (!path.isDirectory() && !path.mkdirs()) {
            throw new IOException("Could not create model directory");
        }
    }

    private static void deleteTree(File file) throws IOException {
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteTree(child);
            }
        }
        if (file.exists() && !file.delete()) {
            throw new IOException("Could not remove old model files");
        }
    }
}
