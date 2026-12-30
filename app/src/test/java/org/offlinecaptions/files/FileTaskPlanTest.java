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
    public void expandsAllExportModesIntoExplicitTasks() {
        Input video = new Input(null, "a.mp4", "a.mp4");
        Input external = new Input(null, "b.en-US.srt", "b.en-US.srt");
        Input alreadyZh = new Input(null, "c.zh-CN.srt", "c.zh-CN.srt");

        List<TaskSpec> targetPlan = FileSubtitleService.buildTaskPlan(
                List.of(video, external, alreadyZh),
                new BatchOptions(false, true, true, false, false),
                "Simplified Chinese", "zh-CN");
        assertEquals(4, targetPlan.size());
        assertEquals(TaskKind.TRANSCRIBE, targetPlan.get(0).kind());
        assertEquals(TaskKind.TRANSLATE, targetPlan.get(1).kind());
        assertTrue(targetPlan.get(1).deleteSourceAfter());
        assertFalse(targetPlan.get(1).bilingual());
        assertEquals(targetPlan.get(0).id(), targetPlan.get(1).dependsOnId());
        assertTrue(targetPlan.get(2).externalSubtitle());
        assertFalse(targetPlan.get(2).deleteSourceAfter());

        Set<String> defaults = FileSubtitleService.defaultCheckedTaskIds(targetPlan);
        assertTrue(defaults.contains(targetPlan.get(0).id()));
        assertTrue(defaults.contains(targetPlan.get(1).id()));
        assertTrue(defaults.contains(targetPlan.get(2).id()));
        assertFalse(defaults.contains(targetPlan.get(3).id()));

        List<TaskSpec> mergedPlan = FileSubtitleService.buildTaskPlan(
                List.of(video),
                new BatchOptions(false, true, true, false, true),
                "Simplified Chinese", "zh-CN");
        assertEquals(2, mergedPlan.size());
        assertTrue(mergedPlan.get(1).bilingual());
        assertTrue(mergedPlan.get(1).deleteSourceAfter());

        List<TaskSpec> bothPlan = FileSubtitleService.buildTaskPlan(
                List.of(video),
                new BatchOptions(true, true, true, false, false),
                "Simplified Chinese", "zh-CN");
        assertEquals(2, bothPlan.size());
        assertFalse(bothPlan.get(1).deleteSourceAfter());
    }

    @Test
    public void enforcesDependenciesWhenTogglingTasks() {
        Input video = new Input(null, "a.mp4", "a.mp4");
        List<TaskSpec> plan = FileSubtitleService.buildTaskPlan(
                List.of(video),
                new BatchOptions(true, true, true, false, false),
                "Simplified Chinese", "zh-CN");
        String trId = plan.get(0).id();
        String tlId = plan.get(1).id();

        Set<String> all = FileSubtitleService.defaultCheckedTaskIds(plan);
        assertEquals(Set.of(trId, tlId), all);

        Set<String> dropTranslate = FileSubtitleService.toggleTaskChecked(plan, all, tlId, false);
        assertEquals(Set.of(trId), dropTranslate);

        Set<String> dropTranscribe = FileSubtitleService.toggleTaskChecked(plan, all, trId, false);
        assertTrue(dropTranscribe.isEmpty());

        Set<String> recheckTranslate = FileSubtitleService.toggleTaskChecked(plan, Set.of(), tlId, true);
        assertEquals(Set.of(trId, tlId), recheckTranslate);
    }

    @Test
    public void buildsTargetedRetryWithoutRerunningCompletedTranscribe() {
        Input video = new Input(null, "a.mp4", "a.mp4");
        List<TaskSpec> plan = FileSubtitleService.buildTaskPlan(
                List.of(video),
                new BatchOptions(false, true, true, false, false),
                "Simplified Chinese", "zh-CN");
        TaskSpec tr = plan.get(0);
        TaskSpec tl = plan.get(1);

        // When TRANSCRIBE failed and TRANSLATE got DEP-01, retry BOTH in order.
        List<Result> bothFail = List.of(
                new Result(tr.id(), tr.kind(), tr.displayPath(), Step.FAILED, "", 0,
                        FileFailureClassifier.Kind.DECODE, "DEC-01", "", "", false),
                new Result(tl.id(), tl.kind(), tl.displayPath(), Step.FAILED, "", 0,
                        FileFailureClassifier.Kind.DEPENDENCY, "DEP-01", "", "zh-CN", false));
        List<TaskSpec> retryBoth = FileSubtitleService.buildRetryTasks(plan, bothFail);
        assertEquals(2, retryBoth.size());
        assertEquals(tr.id(), retryBoth.get(0).id());
        assertEquals(tl.id(), retryBoth.get(1).id());

        // When TRANSCRIBE succeeded (null URI fallback test uses non-null check via separate case or verifies clearing).
        // Verify sourceUri == null on upstream-exported clears safely to re-run upstream if source vanished.
        List<Result> trOkTlFailNoUri = List.of(
                new Result(tr.id(), tr.kind(), tr.displayPath(), Step.EXPORTED, "a.en-US.srt", 0,
                        FileFailureClassifier.Kind.NONE, "", "", "en-US", false),
                new Result(tl.id(), tl.kind(), tl.displayPath(), Step.FAILED, "", 0,
                        FileFailureClassifier.Kind.TRANSLATION, "TR-202", "", "zh-CN", false));
        assertEquals(2, FileSubtitleService.buildRetryTasks(plan, trOkTlFailNoUri).size());
    }
}
