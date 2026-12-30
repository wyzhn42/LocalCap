package org.offlinecaptions.files;

import org.junit.Test;
import org.offlinecaptions.R;
import org.offlinecaptions.core.TranslationException;
import org.offlinecaptions.core.TranslationException.ErrorCode;
import org.offlinecaptions.files.FileFailureClassifier.FailureKey;
import org.offlinecaptions.files.FileFailureClassifier.Kind;
import org.offlinecaptions.files.FileSubtitleService.Result;
import org.offlinecaptions.files.FileSubtitleService.Step;
import org.offlinecaptions.files.FileSubtitleService.TaskKind;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;

public class FileFailureClassifierTest {
    @Test
    public void classifiesNetworkErrorsDuringLlmPhase() {
        assertEquals(Kind.NETWORK, FileFailureClassifier.classify(new SocketTimeoutException("Read timed out"), true));
        assertEquals(Kind.NETWORK, FileFailureClassifier.classify(new UnknownHostException("api.example"), true));
        assertEquals(Kind.NETWORK, FileFailureClassifier.classify(new IOException("HTTP 503: unavailable"), true));
        assertEquals(Kind.NETWORK, FileFailureClassifier.classify(new IOException("HTTP 429: rate limit"), true));
        assertEquals("TR-102", FileFailureClassifier.errorCode(new SocketTimeoutException("Read timed out"), Kind.NETWORK, true));
        assertEquals("TR-101", FileFailureClassifier.errorCode(new UnknownHostException("api.example"), Kind.NETWORK, true));
        assertEquals("TR-429", FileFailureClassifier.errorCode(new IOException("HTTP 429: rate limit"), Kind.NETWORK, true));
    }

    @Test
    public void classifiesTypedTranslationAndDependencyErrors() {
        assertEquals(Kind.TRANSLATION, FileFailureClassifier.classify(new IOException("HTTP 401: invalid key"), true));
        assertEquals("TR-401", FileFailureClassifier.errorCode(new IOException("HTTP 401: invalid key"), Kind.TRANSLATION, true));
        assertEquals(Kind.TRANSLATION, FileFailureClassifier.classify(
                new TranslationException(ErrorCode.TR_202, "finish_reason=length"), true));
        assertEquals("TR-202", FileFailureClassifier.errorCode(
                new TranslationException(ErrorCode.TR_202, "finish_reason=length"), Kind.TRANSLATION, true));
        assertEquals(Kind.DEPENDENCY, FileFailureClassifier.classify(
                new TranslationException(ErrorCode.DEP_01, "blocked"), true));
        assertEquals(R.string.file_fail_tr_202, FileFailureClassifier.rowMessageRes("TR-202", Kind.TRANSLATION));
    }

    @Test
    public void classifiesStorageDecodeAndUnknownErrors() {
        assertEquals(Kind.STORAGE, FileFailureClassifier.classify(new FileNotFoundException("missing"), false));
        assertEquals(Kind.STORAGE, FileFailureClassifier.classify(new IOException("Could not create an SRT document"), false));
        assertEquals(Kind.DECODE, FileFailureClassifier.classify(new IOException("Media file contains no audio track"), false));
        assertEquals(Kind.DECODE, FileFailureClassifier.classify(new IOException("Audio decoder stopped producing samples"), false));
        assertEquals(Kind.UNKNOWN, FileFailureClassifier.classify(new IllegalStateException("unexpected"), false));
    }

    @Test
    public void countsFailedItemsByCategoryAndErrorCode() {
        List<Result> results = List.of(
                new Result("a.mp4", Step.EXPORTED, "a.en-US.srt", 0),
                new Result("tl:b", TaskKind.TRANSLATE, "b.srt", Step.FAILED, "", R.string.file_fail_tr_202, Kind.TRANSLATION, "TR-202", "", "zh-CN", false),
                new Result("tl:c", TaskKind.TRANSLATE, "c.srt", Step.FAILED, "", R.string.file_fail_tr_202, Kind.TRANSLATION, "TR-202", "", "zh-CN", false),
                new Result("b.mp4", Step.FAILED, "", R.string.file_fail_network, Kind.NETWORK),
                new Result("c.mp4", Step.FAILED, "", R.string.file_fail_network),
                new Result("d.mp4", Step.FAILED, "", R.string.file_no_speech),
                new Result("e.srt", Step.CANCELLED, "", 0)
        );
        Map<Kind, Integer> counts = FileFailureClassifier.countFailures(results);
        assertEquals(2, counts.get(Kind.TRANSLATION).intValue());
        assertEquals(2, counts.get(Kind.NETWORK).intValue());
        assertEquals(1, counts.get(Kind.NO_SPEECH).intValue());
        assertEquals(3, counts.size());

        Map<FailureKey, Integer> byCode = FileFailureClassifier.countFailuresByCode(results);
        assertEquals(2, byCode.get(new FailureKey(Kind.TRANSLATION, "TR-202")).intValue());
    }
}
