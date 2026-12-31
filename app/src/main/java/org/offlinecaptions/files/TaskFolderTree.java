package org.offlinecaptions.files;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure-Java folder hierarchy builder and tri-state selection helper for planned batch tasks.
 */
public final class TaskFolderTree {
    public enum CheckState {
        UNCHECKED,
        PARTIAL,
        CHECKED
    }

    public record FolderNode(
            String path,
            String displayName,
            List<FileSubtitleService.TaskSpec> directTasks,
            List<FolderNode> subfolders,
            List<FileSubtitleService.TaskSpec> allTasks
    ) {
        public int checkedCount(Set<String> checkedTaskIds) {
            if (checkedTaskIds == null || checkedTaskIds.isEmpty() || allTasks.isEmpty()) {
                return 0;
            }
            int count = 0;
            for (FileSubtitleService.TaskSpec task : allTasks) {
                if (checkedTaskIds.contains(task.id())) {
                    count++;
                }
            }
            return count;
        }

        public CheckState checkState(Set<String> checkedTaskIds) {
            int count = checkedCount(checkedTaskIds);
            if (count == 0) {
                return CheckState.UNCHECKED;
            }
            if (!allTasks.isEmpty() && count == allTasks.size()) {
                return CheckState.CHECKED;
            }
            return CheckState.PARTIAL;
        }
    }

    public sealed interface DisplayRow permits FolderRow, TaskRow {
        int depth();
    }

    public record FolderRow(FolderNode node, int depth, boolean expanded) implements DisplayRow {}

    public record TaskRow(FileSubtitleService.TaskSpec task, int depth) implements DisplayRow {}

    private static final class MutableNode {
        String path;
        String displayName;
        List<FileSubtitleService.TaskSpec> directTasks = new ArrayList<>();
        Map<String, MutableNode> children = new LinkedHashMap<>();

        MutableNode(String path, String displayName) {
            this.path = path;
            this.displayName = displayName;
        }

        void compactNonRoot() {
            while (directTasks.isEmpty() && children.size() == 1) {
                MutableNode only = children.values().iterator().next();
                path = only.path;
                displayName = displayName + "/" + only.displayName;
                directTasks = only.directTasks;
                children = only.children;
            }
            for (MutableNode child : children.values()) {
                child.compactNonRoot();
            }
        }

        FolderNode freeze() {
            List<FolderNode> frozenChildren = new ArrayList<>(children.size());
            List<FileSubtitleService.TaskSpec> all = new ArrayList<>(directTasks);
            for (MutableNode child : children.values()) {
                FolderNode frozen = child.freeze();
                frozenChildren.add(frozen);
                all.addAll(frozen.allTasks());
            }
            return new FolderNode(
                    path,
                    displayName,
                    List.copyOf(directTasks),
                    List.copyOf(frozenChildren),
                    List.copyOf(all)
            );
        }
    }

    private TaskFolderTree() {}

    public static String folderPath(String displayPath) {
        if (displayPath == null || displayPath.isEmpty()) {
            return "";
        }
        String normalized = stripBoundarySlashes(displayPath);
        int slash = normalized.lastIndexOf('/');
        if (slash <= 0) {
            return "";
        }
        return normalized.substring(0, slash);
    }

    public static String fileName(String displayPath) {
        if (displayPath == null || displayPath.isEmpty()) {
            return "";
        }
        int slash = displayPath.lastIndexOf('/');
        return slash >= 0 ? displayPath.substring(slash + 1) : displayPath;
    }

    public static boolean hasSubfolders(List<FileSubtitleService.TaskSpec> tasks) {
        if (tasks == null || tasks.isEmpty()) {
            return false;
        }
        for (FileSubtitleService.TaskSpec task : tasks) {
            if (!folderPath(task.displayPath()).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    public static FolderNode build(List<FileSubtitleService.TaskSpec> tasks) {
        MutableNode root = new MutableNode("", "");
        if (tasks != null) {
            for (FileSubtitleService.TaskSpec task : tasks) {
                String dir = folderPath(task.displayPath());
                if (dir.isEmpty()) {
                    root.directTasks.add(task);
                    continue;
                }
                MutableNode current = root;
                StringBuilder builtPath = new StringBuilder();
                for (String segment : dir.split("/")) {
                    if (segment.isEmpty()) {
                        continue;
                    }
                    if (builtPath.length() > 0) {
                        builtPath.append('/');
                    }
                    builtPath.append(segment);
                    String fullPath = builtPath.toString();
                    current = current.children.computeIfAbsent(segment, k -> new MutableNode(fullPath, segment));
                }
                current.directTasks.add(task);
            }
        }
        for (MutableNode child : root.children.values()) {
            child.compactNonRoot();
        }
        return root.freeze();
    }

    public static List<DisplayRow> flatten(FolderNode root, Set<String> collapsedPaths, boolean expandAll) {
        if (root == null) {
            return Collections.emptyList();
        }
        List<DisplayRow> rows = new ArrayList<>();
        for (FileSubtitleService.TaskSpec task : root.directTasks()) {
            rows.add(new TaskRow(task, 0));
        }
        for (FolderNode sub : root.subfolders()) {
            appendSubfolder(rows, sub, 0, collapsedPaths, expandAll);
        }
        return rows;
    }

    private static void appendSubfolder(List<DisplayRow> rows, FolderNode node, int depth,
                                        Set<String> collapsedPaths, boolean expandAll) {
        boolean expanded = expandAll || collapsedPaths == null || !collapsedPaths.contains(node.path());
        rows.add(new FolderRow(node, depth, expanded));
        if (!expanded) {
            return;
        }
        for (FileSubtitleService.TaskSpec task : node.directTasks()) {
            rows.add(new TaskRow(task, depth + 1));
        }
        for (FolderNode child : node.subfolders()) {
            appendSubfolder(rows, child, depth + 1, collapsedPaths, expandAll);
        }
    }

    /**
     * Toggles every task in {@code targetTasks} while preserving upstream/downstream dependencies
     * via {@link FileSubtitleService#toggleTaskChecked}.
     */
    public static Set<String> toggleTasksChecked(List<FileSubtitleService.TaskSpec> fullPlan,
                                                   Set<String> currentChecked,
                                                   List<FileSubtitleService.TaskSpec> targetTasks,
                                                   boolean checked) {
        Set<String> next = new LinkedHashSet<>(currentChecked == null ? Collections.emptySet() : currentChecked);
        if (fullPlan == null || targetTasks == null || targetTasks.isEmpty()) {
            return next;
        }
        for (FileSubtitleService.TaskSpec task : targetTasks) {
            next = FileSubtitleService.toggleTaskChecked(fullPlan, next, task.id(), checked);
        }
        return next;
    }

    private static String stripBoundarySlashes(String value) {
        int start = 0;
        int end = value.length();
        while (start < end && value.charAt(start) == '/') {
            start++;
        }
        while (end > start && value.charAt(end - 1) == '/') {
            end--;
        }
        return value.substring(start, end);
    }
}
