# TonSentence plugin development

An installed plugin is a data package. The app contains and owns each Java/native adapter. The importer does not load APKs, native libraries, scripts or DEX from archives, and rejects assets that are not on its bundled allowlist. Plugins operate offline and inherit no network access from this format.

## Version 1 package contract

Build the ZIP using `python3 scripts/package-models.py dist --cache /path/to/cache`. The existing download names are preserved: `TonSentence-model-ID.zip`. Entries:

1. `tonsentence-model.txt` must be first. It contains the catalog ID and a trailing newline.
2. `tonsentence-plugin.properties` declares the capability and the plugin release version. Use UTF-8 plain `key=value`, no comments or escapes, one occurrence of each key. Order among keys is immaterial. The manifest is limited to 1,024 bytes and values must match the app catalog.
3. Include the catalog's exact relative asset paths, `MODEL-LICENSE.txt`, and optionally `NOTICE.txt`. Do not add directory entries or unrelated files.

Example:

    id=nemotron-en-v1
    kind=speech-recognition
    engine=nemotron
    apiVersion=1
    version=1.0.0

The plugin release version is a three-part numeric version (e.g. 1.1.0, no leading zeros) that is independent of the host APK version and the plugin API version. The plugin card and GitHub Release table show the catalog’s plugin version. Release generation checks that each ZIP's ID and manifest match the catalog before writing the table.

Existing original model folders and older official ZIPs without a manifest or without `version` remain valid for version 1.0.0 only. Older APKs may reject a newly versioned manifest; upgrade the APK before using new release assets. Import validates the catalog version, the size and SHA-256 of each required asset, and only then installs atomically. A newer catalog version uses a separate app-private directory; it will not reuse an older version's data even if names and file sizes are the same. Older installed directories are kept for backward compatibility.

The app catalog is authoritative; a ZIP cannot register its own plugin ID, change the model's capability or opt into a new compatibility level.

## Add a model or capability

For an official release, register each new plugin in the app catalog first and build the APK from that same revision. The plugin page automatically lists registered entries even if they are not installed; users of an earlier offline catalog need the updated APK to see new entries.

- For another weight set using an existing engine, add an entry in `speech-recognition/src/main/assets/model-packs.json` with a stable ID, `kind`, `apiVersion`, `version`, engine, display name, licenses and pinned URLs, sizes and SHA-256 digests. Bump `version` when compatible assets change, and publish the revised catalog and ZIP together. Use a new plugin ID for an incompatible layout or adapter contract; the package name is stable across compatible updates.
- For a new speech engine, implement and register its compiled adapter in the `SpeechPluginAdapters` registry. Its factory receives the verified asset path, PCM sample rate and inference-thread budget. Return a `TimedSpeechRecognizer` from `caption-core`: in addition to the live `SpeechRecognizer` lifecycle, `completeFileSegment()` flushes and resets the stream and returns text with segment-relative first/last token seconds (or `NaN` when unavailable). Return the device actually used from `executionDevice()` for the SRT intro; if an accelerator fails and recognition falls back to CPU, report CPU. Each worker owns a separate recognizer instance; an adapter must not share mutable native stream state. Use an explicit `kind` and `apiVersion` in the catalog.
- For a future small language model, add a distinct capability to `ModelPack.PluginKind`, then a typed host registry for text input/output and a pipeline that invokes it explicitly. Reuse catalog, validation, installation and status UI. Give it separate readiness/activation settings; it must never be selected through the speech-model picker. No text-processing plugin is enabled by version 1 of the app.

Test exact checksums, malformed and mismatched manifests, legacy import compatibility, and the intended offline operation on Android before publishing. See `ModelPackStoreTest` for the import fixture format.
