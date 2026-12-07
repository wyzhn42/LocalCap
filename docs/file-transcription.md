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

If the first speech cue starts after 00:00:00,000, the exported SRT opens with a
single line showing TonSentence, the generation time (UTC), the model and the
actual inference device. It takes at most two seconds and never shifts a speech cue.
If the first cue starts at zero, the intro is omitted.

Default SRT output still uses existing punctuation and readability constraints. The
optional **Export settings → Split at speech pauses** mode also uses low-energy
intervals in the audio, token times and English phrase-boundary heuristics. It
chooses cue boundaries together rather than cutting at every quiet interval, caps
the line width to two lines of up to 42 display columns where possible, and keeps
the recognized words and punctuation unchanged.

Token times are accepted only when the normalized token pieces exactly match the
final transcript and the timestamps are monotonic. For example, if Whisper or Qwen
changed the words, the original Zipformer token timestamps are not copied onto the
changed words. The exporter instead estimates word positions within the segment
and uses nearby pauses with a weaker weight. Cues remain monotonic; the per-word
times are estimates, not forced alignment. There is no change to live captions.

The option is off by default. The exporter saves the choice with each new job;
changing it does not affect an active or paused job. No extra model or internet
connection is required. Background music and rapid speech can still make quiet
intervals ambiguous.

This first iteration does not add punctuation. An optional text boundary model
can be evaluated separately if insufficient pauses still cause awkward breaks.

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
4. Generate both default and pause-based SRTs from the same audio and model. Compare
   an unpunctuated stretch, a pause inside a phrase and fast dialogue with music.
   Check that no words are lost or duplicated, timecodes remain in order, and
   the setting does not change a previously paused job. The TED examples in
   [live caption checks](live-caption-check.md) also have official transcripts; use
   legally available local audio for file export.
