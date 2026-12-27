package org.offlinecaptions.files;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.os.CancellationSignal;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;

import org.offlinecaptions.core.SubtitleFormats;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class FolderVideos {
    private static final String[] COLUMNS = {
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE
    };

    private record Directory(String id, String prefix) {}

    private FolderVideos() {}

    public static List<FileSubtitleService.Input> scan(ContentResolver resolver, Uri tree, CancellationSignal cancel)
            throws IOException {
        ArrayDeque<Directory> directories = new ArrayDeque<>();
        Set<String> visited = new HashSet<>();
        List<FileSubtitleService.Input> files = new ArrayList<>();
        String root = DocumentsContract.getTreeDocumentId(tree);
        directories.add(new Directory(root, ""));
        visited.add(root);

        while (!directories.isEmpty()) {
            cancel.throwIfCanceled();
            Directory directory = directories.removeFirst();
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, directory.id());
            try (Cursor cursor = resolver.query(children, COLUMNS, null, null, null, cancel)) {
                if (cursor == null) {
                    throw new IOException("The document provider did not list the folder");
                }
                int idColumn = cursor.getColumnIndexOrThrow(Document.COLUMN_DOCUMENT_ID);
                int nameColumn = cursor.getColumnIndexOrThrow(Document.COLUMN_DISPLAY_NAME);
                int mimeColumn = cursor.getColumnIndexOrThrow(Document.COLUMN_MIME_TYPE);
                while (cursor.moveToNext()) {
                    cancel.throwIfCanceled();
                    String id = cursor.getString(idColumn);
                    if (id == null || !visited.add(id)) {
                        continue;
                    }
                    String name = cursor.getString(nameColumn);
                    if (name == null || name.trim().isEmpty()) {
                        name = id;
                    }
                    String path = directory.prefix() + name;
                    String mime = cursor.getString(mimeColumn);
                    if (Document.MIME_TYPE_DIR.equals(mime)) {
                        directories.addLast(new Directory(id, path + "/"));
                    } else if (isVideo(name, mime) || isAudio(name, mime) || isSubtitle(name, mime)) {
                        Uri file = DocumentsContract.buildDocumentUriUsingTree(tree, id);
                        files.add(new FileSubtitleService.Input(file, name, path));
                    }
                }
            }
        }
        files.sort(Comparator.comparing(FileSubtitleService.Input::displayPath, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(FileSubtitleService.Input::displayPath));
        return files;
    }

    private static boolean isSubtitle(String name, String mime) {
        if ("application/x-subrip".equalsIgnoreCase(mime) || "text/vtt".equalsIgnoreCase(mime)) {
            return true;
        }
        return SubtitleFormats.isSubtitleName(name);
    }

    private static boolean isAudio(String name, String mime) {
        if (mime != null && mime.startsWith("audio/")) {
            return true;
        }
        if (mime != null && !mime.isEmpty() && !"application/octet-stream".equals(mime)) {
            return false;
        }
        int dot = name.lastIndexOf('.');
        if (dot < 0) {
            return false;
        }
        return switch (name.substring(dot + 1).toLowerCase(Locale.ROOT)) {
            case "mp3", "m4a", "aac", "wav", "flac", "ogg", "opus", "wma" -> true;
            default -> false;
        };
    }

    private static boolean isVideo(String name, String mime) {
        if (mime != null && mime.startsWith("video/")) {
            return true;
        }
        if (mime != null && !mime.isEmpty() && !"application/octet-stream".equals(mime)
                && !"application/x-matroska".equals(mime)) {
            return false;
        }
        int dot = name.lastIndexOf('.');
        if (dot < 0) {
            return false;
        }
        return switch (name.substring(dot + 1).toLowerCase(Locale.ROOT)) {
            case "mp4", "m4v", "mkv", "webm", "mov", "avi", "ts", "mts", "m2ts",
                    "3gp", "3g2", "flv", "wmv", "mpg", "mpeg", "ogv" -> true;
            default -> false;
        };
    }
}
