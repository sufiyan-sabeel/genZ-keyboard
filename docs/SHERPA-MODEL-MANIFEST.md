# sherpa-onnx model manifest

Every sherpa model the app may download, with the values that are pinned in
`SherpaModelManager.CATALOG`. **The SHA-256 values are taken from the `digest` field GitHub publishes
for each release asset — they are not computed from a file the app downloaded.**

Verified on 2026-12-12 against the `asr-models` release of `github.com/k2-fsa/sherpa-onnx`:

| id | Archive | Bytes | SHA-256 | Languages |
| --- | --- | --- | --- | --- |
| `moonshine-tiny` | `sherpa-onnx-moonshine-tiny-en-quantized-2026-02-27.tar.bz2` | 29,858,559 | `9ec31b342d8fa3240c3b81b8f82e1cf7e3ac467c93ca5a999b741d5887164f8d` | en |
| `parakeet-110m` | `sherpa-onnx-nemo-parakeet_tdt_ctc_110m-en-36000-int8.tar.bz2` | 104,337,827 | `17f945007b52ccd8b7200ffc7c5652e9e8e961dfdf479cefcabd06cf5703630b` | en |

## How the values were obtained

```bash
gh api repos/k2-fsa/sherpa-onnx/releases/tags/asr-models \
  --jq '.assets[] | select(.name|test("moonshine-tiny-en-quantized|parakeet_tdt_ctc_110m")) | "\(.name) \(.size) \(.digest)"'
```

The digest returned by GitHub for both assets matched, byte for byte, a local `sha256sum` of the
archives downloaded from the canonical URLs — so the pinned value comes from the publisher, and the
download was confirmed to match it.

## What the app does with them

1. Streams the archive to a temp file, hashing as it writes.
2. Compares against the pinned SHA-256 **before** extraction; a mismatch deletes the file and shows
   "Архив модели не совпал по SHA-256".
3. Extracts to a `.part` directory, then renames it only if the expected files are present
   (`tokens.txt` plus the model files for that family).
4. A failed extraction removes both the archive and the partial directory.

## Adding a model

Add an entry only after:

- downloading the archive from the `asr-models` release,
- reading its `digest` from the GitHub API (not from the local file),
- listing the archive contents to confirm the file layout the engine will be configured with,
- recording the language set the model actually supports.
