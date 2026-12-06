# File transcription

The displayed percentage is processed audio time divided by total audio time. The ETA
uses observed media seconds processed per wall-clock second across active workers,
excluding already-completed checkpoint time. If an unfinished file does not report audio
duration or there is not yet enough observed throughput, the time is left unknown.
Long single files are decoded sequentially. For batches with two or more unfinished
files, the Nemotron adapter may run two independent recognizers when Android reports
enough memory and CPU capacity. Other cases use one recognizer. There is no guaranteed
speed multiplier: media decoding, storage speed, thermals and model inference all matter.

The running export uses an Android foreground service with a time-bounded partial wake lock,
so the display can turn off. A provider that supports persistent Android document permissions
can resume after pausing or restarting the app. The same original files and destination
must remain accessible; if access was revoked, discard and reselect them. On Android 15+
a background media-processing foreground service is subject to the system time limit.
Reopen the app and use **Resume previous export** after an OS stop. A source that supplies
only a temporary document grant can run in the background but cannot resume after exit.

Each file's checkpoint contains a finalized audio timestamp, subtitle byte length, cue count
and last cue end. The app persists it at recognized segment boundaries, about every 20 seconds
of media time, and flushes the exact durable text prefix before advancing the checkpoint.
On resume it seeks just before the checkpoint, skips the already processed PCM and truncates
uncommitted subtitle text. At most the uncommitted tail is reprocessed. Already published
files are skipped; an interrupted output copy normally rewrites the same document. A document
provider controls its own storage consistency; this does not promise crash atomicity on
third-party cloud drives.

SRT output uses ASR endpoints and the first/last available token timestamps for each ASR
segment, then splits the recognized text using punctuation and readability constraints.
Long unpunctuated output is split using available word/character boundaries. Cue times inside
a segment are estimated, not word-aligned. This is layout and timing post-processing: it
does not infer punctuation or rewrite the transcript. A future punctuation adapter should
receive the original tokens and timestamps, only add punctuation, and leave token ordering
and timing intact. Compare it to the current deterministic splitter on the same clips,
checking excessive cue length, short flashing cues, and manually annotated sentence breaks.

## Android smoke checklist

1. Export two known speech clips of different lengths and check SRT order per file,
   the whole-batch estimate, notification, and same-base-name collision handling.
2. Start a long local file, turn off the screen, then reopen the app. Pause after a
   checkpoint, force-stop, relaunch and resume. Verify increasing SRT indexes and times,
   and compare the audio around the resume point against a fresh export.
3. On a low-memory device verify sequential jobs. On a capable device benchmark the
   same two files with sequential and two-worker settings and log total wall time,
   thermal conditions and memory. Verify that live captions and a file job are still
   mutually exclusive.
4. Compare a punctuation-rich spoken clip and a long unpunctuated Nemotron transcript.
   Check that no source words are lost or duplicated at adjacent cue boundaries.
