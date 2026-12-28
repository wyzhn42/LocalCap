package org.offlinecaptions.files;

import static org.junit.Assert.assertEquals;

import org.junit.Test;
import org.offlinecaptions.R;
import org.offlinecaptions.files.FileFailureClassifier.Kind;
import org.offlinecaptions.files.FileSubtitleService.Result;
import org.offlinecaptions.files.FileSubtitleService.Step;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Map;

public class FileFailureClassifierTest {
    @Test
    public void classifiesNetworkErrorsDuringLlmPhase() {
        assertEquals(Kind.NETWORK, FileFailureClassifier.classify(new SocketTimeoutException("Read timed out"), true));
        assertEquals(Kind.NETWORK, FileFailureClassifier.classify(new UnknownHostException("api.example"), true));
        assertEquals(Kind.NETWORK, FileFailureClassifier.classify(new IOException("HTTP 503: unavailable"), true));
        assertEquals(Kind.NETWORK, FileFailureClassifier.classify(new IOException("HTTP 429: rate limit"), true));
    }

    @Test
    public void classifiesNonNetworkLlmErrorsAsTranslation() {
        assertEquals(Kind.TRANSLATION, FileFailureClassifier.classify(new IOException("HTTP 401: invalid key"), true));
        assertEquals(Kind.TRANSLATION, FileFailureClassifier.classify(new IOException("Incomplete subtitle translation batch"), false));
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
    public void countsOnlyFailedItemsByCategory() {
        List<Result> results = List.of(
                new Result("a.mp4", Step.EXPORTED, "a.srt", 0),
                new Result("b.mp4", Step.FAILED, "", R.string.file_fail_network, Kind.NETWORK),
                new Result("c.mp4", Step.FAILED, "", R.string.file_fail_network),
                new Result("d.mp4", Step.FAILED, "", R.string.file_no_speech),
                new Result("e.srt", Step.CANCELLED, "", 0)
        );
        Map<Kind, Integer> counts = FileFailureClassifier.countFailures(results);
        assertEquals(2, counts.get(Kind.NETWORK).intValue());
        assertEquals(1, counts.get(Kind.NO_SPEECH).intValue());
        assertEquals(2, counts.size());
    }
}
