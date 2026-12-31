package org.offlinecaptions.files;

import org.junit.Test;
import org.offlinecaptions.files.FileSubtitleService.BatchOptions;
import org.offlinecaptions.files.FileSubtitleService.Input;
import org.offlinecaptions.files.FileSubtitleService.Result;
import org.offlinecaptions.files.FileSubtitleService.Step;
import org.offlinecaptions.files.FileSubtitleService.TaskKind;
import org.offlinecaptions.files.FileSubtitleService.TaskSpec;

import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class FileTaskPlanTest {
    @Test
    public void expandsAllExportModesIntoUnifiedTwoStageTasks() {
        Input video = new Input(null, "a.mp4", "a.mp4");
        Input external = new Input(null, "b.en-US.srt", "b.en-US.srt");
        Input alreadyZh = new Input(null, "c.zh-CN.srt", "c.zh-CN.srt");

        List<TaskSpec> targetPlan = FileSubtitleService.buildTaskPlan(
                List.of(video, external, alreadyZh),
                new BatchOptions(false, true, false),
                "Simplified Chinese", "zh-CN");
        assertEquals(6, targetPlan.size());
        assertEquals(TaskKind.TRANSCRIBE, targetPlan.get(0).kind());
        assertEquals(TaskKind.TRANSLATE, targetPlan.get(1).kind());
        assertTrue(targetPlan.get(1).deleteSourceAfter());
        assertFalse(targetPlan.get(1).bilingual());
        assertFalse(targetPlan.get(0).externalSubtitle());
        assertFalse(targetPlan.get(1).externalSubtitle());
        assertEquals(targetPlan.get(0).id(), targetPlan.get(1).dependsOnId());

        assertEquals(TaskKind.FORMAT, targetPlan.get(2).kind());
        assertEquals("fmt:b.en-US.srt", targetPlan.get(2).id());
        assertTrue(targetPlan.get(2).externalSubtitle());
        assertEquals(TaskKind.TRANSLATE, targetPlan.get(3).kind());
        assertTrue(targetPlan.get(3).externalSubtitle());
        assertEquals(targetPlan.get(2).id(), targetPlan.get(3).dependsOnId());
        assertTrue(targetPlan.get(3).deleteSourceAfter());

        // When translating, default selection skips BOTH fmt: and tl: for already-target-language external subtitles.
        Set<String> defaults = FileSubtitleService.defaultCheckedTaskIds(targetPlan);
        assertTrue(defaults.contains(targetPlan.get(0).id()));
        assertTrue(defaults.contains(targetPlan.get(1).id()));
        assertTrue(defaults.contains(targetPlan.get(2).id()));
        assertTrue(defaults.contains(targetPlan.get(3).id()));
        assertFalse(defaults.contains(targetPlan.get(4).id()));
        assertFalse(defaults.contains(targetPlan.get(5).id()));

        // When translation is OFF (EXPORT_SOURCE), already-target-language external subtitles ARE checked for FORMAT.
        List<TaskSpec> sourceOnly = FileSubtitleService.buildTaskPlan(
                List.of(video, alreadyZh),
                new BatchOptions(true, false, false),
                "Simplified Chinese", "zh-CN");
        assertEquals(2, sourceOnly.size());
        assertEquals(TaskKind.TRANSCRIBE, sourceOnly.get(0).kind());
        assertEquals(TaskKind.FORMAT, sourceOnly.get(1).kind());
        Set<String> sourceDefaults = FileSubtitleService.defaultCheckedTaskIds(sourceOnly);
        assertEquals(Set.of(sourceOnly.get(0).id(), sourceOnly.get(1).id()), sourceDefaults);

        List<TaskSpec> mergedPlan = FileSubtitleService.buildTaskPlan(
                List.of(video, external),
                new BatchOptions(false, true, true),
                "Simplified Chinese", "zh-CN");
        assertEquals(4, mergedPlan.size());
        assertTrue(mergedPlan.get(1).bilingual());
        assertTrue(mergedPlan.get(1).deleteSourceAfter());
        assertTrue(mergedPlan.get(3).bilingual());
        assertTrue(mergedPlan.get(3).deleteSourceAfter());

        List<TaskSpec> bothPlan = FileSubtitleService.buildTaskPlan(
                List.of(video, external),
                new BatchOptions(true, true, false),
                "Simplified Chinese", "zh-CN");
        assertEquals(4, bothPlan.size());
        assertFalse(bothPlan.get(1).deleteSourceAfter());
        assertFalse(bothPlan.get(3).deleteSourceAfter());
    }

    @Test
    public void enforcesDependenciesWhenTogglingTranscribeAndFormatTasks() {
        Input video = new Input(null, "a.mp4", "a.mp4");
        Input sub = new Input(null, "b.en-US.srt", "b.en-US.srt");
        List<TaskSpec> plan = FileSubtitleService.buildTaskPlan(
                List.of(video, sub),
                new BatchOptions(true, true, false),
                "Simplified Chinese", "zh-CN");
        String trId = plan.get(0).id();
        String vTlId = plan.get(1).id();
        String fmtId = plan.get(2).id();
        String sTlId = plan.get(3).id();

        Set<String> all = FileSubtitleService.defaultCheckedTaskIds(plan);
        assertEquals(Set.of(trId, vTlId, fmtId, sTlId), all);

        Set<String> dropTranslate = FileSubtitleService.toggleTaskChecked(plan, all, vTlId, false);
        assertEquals(Set.of(trId, fmtId, sTlId), dropTranslate);

        Set<String> dropTranscribe = FileSubtitleService.toggleTaskChecked(plan, all, trId, false);
        assertEquals(Set.of(fmtId, sTlId), dropTranscribe);

        Set<String> dropFormat = FileSubtitleService.toggleTaskChecked(plan, dropTranscribe, fmtId, false);
        assertTrue(dropFormat.isEmpty());

        Set<String> recheckSubTranslate = FileSubtitleService.toggleTaskChecked(plan, Set.of(), sTlId, true);
        assertEquals(Set.of(fmtId, sTlId), recheckSubTranslate);
    }

    @Test
    public void buildsTargetedRetryAndPreservesExternalSubtitleFlag() {
        Input video = new Input(null, "a.mp4", "a.mp4");
        Input sub = new Input(null, "b.en-US.srt", "b.en-US.srt");
        List<TaskSpec> plan = FileSubtitleService.buildTaskPlan(
                List.of(video, sub),
                new BatchOptions(false, true, false),
                "Simplified Chinese", "zh-CN");
        TaskSpec tr = plan.get(0);
        TaskSpec vTl = plan.get(1);
        TaskSpec fmt = plan.get(2);
        TaskSpec sTl = plan.get(3);

        // When Stage 1 failed and TRANSLATE got DEP-01, retry BOTH in order.
        List<Result> bothFail = List.of(
                new Result(tr.id(), tr.kind(), tr.displayPath(), Step.FAILED, "", 0,
                        FileFailureClassifier.Kind.DECODE, "DEC-01", "", "", false),
                new Result(vTl.id(), vTl.kind(), vTl.displayPath(), Step.FAILED, "", 0,
                        FileFailureClassifier.Kind.DEPENDENCY, "DEP-01", "", "zh-CN", false),
                new Result(fmt.id(), fmt.kind(), fmt.displayPath(), Step.FAILED, "", 0,
                        FileFailureClassifier.Kind.STORAGE, "IO-01", "", "", false),
                new Result(sTl.id(), sTl.kind(), sTl.displayPath(), Step.FAILED, "", 0,
                        FileFailureClassifier.Kind.DEPENDENCY, "DEP-01", "", "zh-CN", false));
        List<TaskSpec> retryBoth = FileSubtitleService.buildRetryTasks(plan, bothFail);
        assertEquals(4, retryBoth.size());
        assertEquals(tr.id(), retryBoth.get(0).id());
        assertEquals(vTl.id(), retryBoth.get(1).id());
        assertFalse(retryBoth.get(1).externalSubtitle());
        assertEquals(fmt.id(), retryBoth.get(2).id());
        assertEquals(sTl.id(), retryBoth.get(3).id());
        assertTrue(retryBoth.get(3).externalSubtitle());
        assertEquals("b.en-US.srt", retryBoth.get(3).sourceName());

        // When Stage 1 succeeded without a resolved URI, re-queue Stage 1 safely.
        List<Result> trOkTlFailNoUri = List.of(
                new Result(tr.id(), tr.kind(), tr.displayPath(), Step.EXPORTED, "a.en-US.srt", 0,
                        FileFailureClassifier.Kind.NONE, "", "", "en-US", false),
                new Result(vTl.id(), vTl.kind(), vTl.displayPath(), Step.FAILED, "", 0,
                        FileFailureClassifier.Kind.TRANSLATION, "TR-202", "", "zh-CN", false),
                new Result(fmt.id(), fmt.kind(), fmt.displayPath(), Step.EXPORTED, "b.en-US.srt", 0,
                        FileFailureClassifier.Kind.NONE, "", "", "en-US", false),
                new Result(sTl.id(), sTl.kind(), sTl.displayPath(), Step.EXPORTED, "b.zh-CN.srt", 0,
                        FileFailureClassifier.Kind.NONE, "", "", "zh-CN", false));
        assertEquals(2, FileSubtitleService.buildRetryTasks(plan, trOkTlFailNoUri).size());
    }

    @Test
    public void assignsLanguageSubfoldersIdenticallyForTranscribeAndFormat() {
        Input video = new Input(null, "a.mp4", "a.mp4");
        Input external = new Input(null, "b.en-US.srt", "b.en-US.srt");

        // EXPORT_SOURCE: single kept language -> root folder.
        List<TaskSpec> srcOnly = FileSubtitleService.buildTaskPlan(
                List.of(video, external), new BatchOptions(true, false, false),
                "Simplified Chinese", "zh-CN");
        assertFalse(srcOnly.get(0).useLanguageSubfolder());
        assertFalse(srcOnly.get(1).useLanguageSubfolder());

        // EXPORT_TARGET: intermediate Stage 1 deleted -> root folder.
        List<TaskSpec> targetOnly = FileSubtitleService.buildTaskPlan(
                List.of(video, external), new BatchOptions(false, true, false),
                "Simplified Chinese", "zh-CN");
        assertFalse(targetOnly.get(0).useLanguageSubfolder());
        assertFalse(targetOnly.get(1).useLanguageSubfolder());
        assertFalse(targetOnly.get(2).useLanguageSubfolder());
        assertFalse(targetOnly.get(3).useLanguageSubfolder());

        // EXPORT_MERGED: intermediate Stage 1 deleted -> root folder.
        List<TaskSpec> merged = FileSubtitleService.buildTaskPlan(
                List.of(video, external), new BatchOptions(false, true, true),
                "Simplified Chinese", "zh-CN");
        for (TaskSpec task : merged) {
            assertFalse(task.useLanguageSubfolder());
        }

        // EXPORT_BOTH: kept Stage 1 (both TRANSCRIBE and FORMAT) + TRANSLATE -> all use language subfolders.
        List<TaskSpec> both = FileSubtitleService.buildTaskPlan(
                List.of(video, external), new BatchOptions(true, true, false),
                "Simplified Chinese", "zh-CN");
        for (TaskSpec task : both) {
            assertTrue(task.useLanguageSubfolder());
        }

        // EXPORT_BOTH when user unchecks TRANSLATE -> single kept language -> root folder.
        List<TaskSpec> stage1Only = FileSubtitleService.assignLanguageSubfolders(List.of(both.get(0), both.get(2)));
        assertFalse(stage1Only.get(0).useLanguageSubfolder());
        assertFalse(stage1Only.get(1).useLanguageSubfolder());

        // Mixed kept-source FORMAT + deleted-source pair: deleted intermediate stays false while kept & translated are true.
        TaskSpec keptFmt = new TaskSpec("fmt:kept", TaskKind.FORMAT, "", null, "k.srt", "k.srt", "",
                true, false, false, "", "", "", "", "", 0L, 0, false);
        TaskSpec tempFmt = new TaskSpec("fmt:temp", TaskKind.FORMAT, "", null, "t.srt", "t.srt", "",
                true, false, false, "", "", "", "", "", 0L, 1, false);
        TaskSpec tempTl = new TaskSpec("tl:temp", TaskKind.TRANSLATE, "fmt:temp", null, "t.srt", "t.srt", "",
                true, false, true, "Simplified Chinese", "zh-CN", "", "", "", 0L, 2, false);
        List<TaskSpec> mixedKeepDel = FileSubtitleService.assignLanguageSubfolders(List.of(keptFmt, tempFmt, tempTl));
        assertTrue(mixedKeepDel.get(0).useLanguageSubfolder());
        assertFalse(mixedKeepDel.get(1).useLanguageSubfolder());
        assertTrue(mixedKeepDel.get(2).useLanguageSubfolder());

        // buildRetryTasks preserves useLanguageSubfolder == true on retried tasks.
        List<Result> bothResults = List.of(
                new Result(both.get(0).id(), TaskKind.TRANSCRIBE, both.get(0).displayPath(), Step.EXPORTED,
                        "en-US/a.en-US.srt", 0, FileFailureClassifier.Kind.NONE, "", "", "en-US", false),
                new Result(both.get(1).id(), TaskKind.TRANSLATE, both.get(1).displayPath(), Step.FAILED,
                        "", 0, FileFailureClassifier.Kind.TRANSLATION, "TR-5XX", "", "zh-CN", false),
                new Result(both.get(2).id(), TaskKind.FORMAT, both.get(2).displayPath(), Step.EXPORTED,
                        "en-US/b.en-US.srt", 0, FileFailureClassifier.Kind.NONE, "", "", "en-US", false),
                new Result(both.get(3).id(), TaskKind.TRANSLATE, both.get(3).displayPath(), Step.EXPORTED,
                        "zh-CN/b.zh-CN.srt", 0, FileFailureClassifier.Kind.NONE, "", "", "zh-CN", false));
        List<TaskSpec> retried = FileSubtitleService.buildRetryTasks(both, bothResults);
        assertEquals(2, retried.size());
        assertTrue(retried.get(0).useLanguageSubfolder());
        assertTrue(retried.get(1).useLanguageSubfolder());
    }

    @Test
    public void sanitizesLanguageSubfolderNames() {
        assertEquals("zh-CN", FileSubtitleExporter.resolveSubfolderName(true, "zh-CN"));
        assertEquals("en-US_zh-CN", FileSubtitleExporter.resolveSubfolderName(true, "en-US_zh-CN"));
        assertEquals("", FileSubtitleExporter.resolveSubfolderName(false, "zh-CN"));
        assertEquals("", FileSubtitleExporter.resolveSubfolderName(true, ""));
        assertEquals("", FileSubtitleExporter.sanitizeFolderName(".."));
        assertEquals("", FileSubtitleExporter.sanitizeFolderName("."));
        assertEquals("a_b_c", FileSubtitleExporter.sanitizeFolderName("a/b\\c"));
        assertEquals("zh_CN", FileSubtitleExporter.sanitizeFolderName("zh:CN"));
    }
}
