package org.offlinecaptions.files;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class TaskFolderTreeTest {

    private static FileSubtitleService.Input input(String displayPath) {
        String name = TaskFolderTree.fileName(displayPath);
        return new FileSubtitleService.Input(null, name, displayPath);
    }

    @Test
    public void parsesFolderPathsAndFileNames() {
        assertEquals("", TaskFolderTree.folderPath("lecture.mp4"));
        assertEquals("", TaskFolderTree.folderPath(""));
        assertEquals("", TaskFolderTree.folderPath(null));
        assertEquals("Season 01", TaskFolderTree.folderPath("Season 01/ep01.mp4"));
        assertEquals("Season 01/Subtitles", TaskFolderTree.folderPath("Season 01/Subtitles/ep01.vtt"));
        assertEquals("a/b", TaskFolderTree.folderPath("/a/b/c.srt"));

        assertEquals("lecture.mp4", TaskFolderTree.fileName("lecture.mp4"));
        assertEquals("ep01.vtt", TaskFolderTree.fileName("Season 01/Subtitles/ep01.vtt"));
    }

    @Test
    public void buildsNestedTreeAndCompactsSingleChildEmptyChains() {
        FileSubtitleService.BatchOptions opts = new FileSubtitleService.BatchOptions(true, true, true);
        List<FileSubtitleService.TaskSpec> plan = FileSubtitleService.buildTaskPlan(List.of(
                input("root.mp4"),
                input("Season 01/ep01.mp4"),
                input("Season 01/Subtitles/ep01.vtt"),
                input("Archive/2026/Talks/keynote.mkv")
        ), opts, "zh-CN", "zh-CN");

        assertTrue(TaskFolderTree.hasSubfolders(plan));
        TaskFolderTree.FolderNode root = TaskFolderTree.build(plan);
        assertEquals(2, root.directTasks().size());
        assertEquals(2, root.subfolders().size());

        TaskFolderTree.FolderNode season = root.subfolders().get(0);
        assertEquals("Season 01", season.path());
        assertEquals("Season 01", season.displayName());
        assertEquals(2, season.directTasks().size());
        assertEquals(1, season.subfolders().size());
        assertEquals(4, season.allTasks().size());

        TaskFolderTree.FolderNode subs = season.subfolders().get(0);
        assertEquals("Season 01/Subtitles", subs.path());
        assertEquals("Subtitles", subs.displayName());
        assertEquals(2, subs.allTasks().size());

        TaskFolderTree.FolderNode compacted = root.subfolders().get(1);
        assertEquals("Archive/2026/Talks", compacted.path());
        assertEquals("Archive/2026/Talks", compacted.displayName());
        assertEquals(2, compacted.allTasks().size());
    }

    @Test
    public void flattensRespectingCollapsedStateAndExpandAll() {
        FileSubtitleService.BatchOptions opts = new FileSubtitleService.BatchOptions(true, false, false);
        List<FileSubtitleService.TaskSpec> plan = FileSubtitleService.buildTaskPlan(List.of(
                input("root.mp4"),
                input("S01/a.mp4"),
                input("S01/Subs/a.srt"),
                input("Extras/b.mp4")
        ), opts, "zh-CN", "zh-CN");

        TaskFolderTree.FolderNode root = TaskFolderTree.build(plan);
        assertTrue(TaskFolderTree.hasSubfolders(plan));

        List<TaskFolderTree.DisplayRow> expanded = TaskFolderTree.flatten(root, Collections.emptySet(), false);
        assertEquals(7, expanded.size());
        assertTrue(expanded.get(0) instanceof TaskFolderTree.TaskRow tr && tr.depth() == 0);
        assertTrue(expanded.get(1) instanceof TaskFolderTree.FolderRow fr && fr.depth() == 0 && fr.expanded());
        assertTrue(expanded.get(2) instanceof TaskFolderTree.TaskRow tr && tr.depth() == 1);
        assertTrue(expanded.get(3) instanceof TaskFolderTree.FolderRow fr && fr.depth() == 1 && fr.expanded());
        assertTrue(expanded.get(4) instanceof TaskFolderTree.TaskRow tr && tr.depth() == 2);
        assertTrue(expanded.get(5) instanceof TaskFolderTree.FolderRow fr && fr.depth() == 0 && fr.expanded());
        assertTrue(expanded.get(6) instanceof TaskFolderTree.TaskRow tr && tr.depth() == 1);

        Set<String> collapsed = Set.of("S01");
        List<TaskFolderTree.DisplayRow> withCollapsed = TaskFolderTree.flatten(root, collapsed, false);
        assertEquals(4, withCollapsed.size());
        assertTrue(withCollapsed.get(1) instanceof TaskFolderTree.FolderRow fr && !fr.expanded());
        assertTrue(withCollapsed.get(2) instanceof TaskFolderTree.FolderRow fr && fr.node().displayName().equals("Extras"));
        assertTrue(withCollapsed.get(3) instanceof TaskFolderTree.TaskRow tr && tr.depth() == 1);

        List<TaskFolderTree.DisplayRow> forced = TaskFolderTree.flatten(root, collapsed, true);
        assertEquals(7, forced.size());
    }

    @Test
    public void tracksCheckStateAndTogglesEntireFolderWithDependencies() {
        FileSubtitleService.BatchOptions opts = new FileSubtitleService.BatchOptions(true, true, false);
        List<FileSubtitleService.TaskSpec> plan = FileSubtitleService.buildTaskPlan(List.of(
                input("root.mp4"),
                input("S01/ep01.mp4"),
                input("S01/Subs/ep01.vtt")
        ), opts, "zh-CN", "zh-CN");

        TaskFolderTree.FolderNode root = TaskFolderTree.build(plan);
        TaskFolderTree.FolderNode season = root.subfolders().get(0);
        TaskFolderTree.FolderNode subs = season.subfolders().get(0);

        Set<String> checked = new LinkedHashSet<>(FileSubtitleService.defaultCheckedTaskIds(plan));
        assertEquals(TaskFolderTree.CheckState.CHECKED, season.checkState(checked));
        assertEquals(4, season.checkedCount(checked));

        // Uncheck entire nested Subs folder -> parent Season becomes PARTIAL
        checked = TaskFolderTree.toggleTasksChecked(plan, checked, subs.allTasks(), false);
        assertEquals(TaskFolderTree.CheckState.UNCHECKED, subs.checkState(checked));
        assertEquals(TaskFolderTree.CheckState.PARTIAL, season.checkState(checked));
        assertEquals(2, season.checkedCount(checked));

        // Re-check only dependent TRANSLATE in Subs -> upstream FORMAT gets checked automatically via dependency rule
        FileSubtitleService.TaskSpec subsTranslate = subs.directTasks().get(1);
        checked = TaskFolderTree.toggleTasksChecked(plan, checked, List.of(subsTranslate), true);
        assertEquals(TaskFolderTree.CheckState.CHECKED, subs.checkState(checked));
        assertEquals(TaskFolderTree.CheckState.CHECKED, season.checkState(checked));

        // Uncheck entire Season -> clears all 4 tasks in Season + Subs while preserving root.mp4
        checked = TaskFolderTree.toggleTasksChecked(plan, checked, season.allTasks(), false);
        assertEquals(TaskFolderTree.CheckState.UNCHECKED, season.checkState(checked));
        assertEquals(2, checked.size());
    }

    @Test
    public void reportsNoSubfoldersForFlatPlans() {
        FileSubtitleService.BatchOptions opts = new FileSubtitleService.BatchOptions(true, false, false);
        List<FileSubtitleService.TaskSpec> plan = FileSubtitleService.buildTaskPlan(List.of(
                input("a.mp4"), input("b.srt")
        ), opts, "zh-CN", "zh-CN");
        assertFalse(TaskFolderTree.hasSubfolders(plan));
        assertTrue(TaskFolderTree.build(plan).subfolders().isEmpty());
    }
}
