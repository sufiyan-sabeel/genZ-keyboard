# Migrating GenZ Keyboard to upstream Expressive Keyboard 11.3.2

Scope assessment produced **before** any code change. The numbers below decide the plan, so read them
first.

## What the two codebases are

| | GenZ Keyboard (`com.genz.keyboard`) | Upstream 11.3.2 (`com.expressive.keyboard`) |
| --- | --- | --- |
| Version | 1.0.7 (versionCode 12) | 11.3.2 (versionCode 44) |
| Kotlin files | 121 | 93 |
| Kotlin lines | 42,233 | 63,923 |
| Signature lineage | none in repo | `signing/rotation.lineage` (Play key rotation) |

They are **not the same codebase at different ages**. Each has features the other does not have.

## The divergence, measured

| Measure | Count |
| --- | --- |
| Files present in both | 57 |
| Shared files that are byte-identical | **0** |
| Lines upstream added/changed in shared files | **+17,653** |
| Lines upstream removed/changed in shared files | **−4,731** |
| Files only in upstream | **36** |
| Files only in GenZ | **64** |

### Files only upstream — features GenZ lacks

GL keyboard layers (`GlLayer`, `GlTextures`, `GlTextureStore`, `GlQuality`, `PluginGl`), video and
photo keyboards (`KeyboardVideo`, `KeyboardPhoto`, `UserPictures`, `MediaAccess`), neural prediction
and swipe (`NeuralLM`, `NeuralSwipe`), the QuickJS plugin runtime (`QuickJsPluginRuntime`,
`PluginScriptRuntime`, `PluginArchive`, `PluginLink`, `PluginInputEvents`, `PluginSettingsLayout`,
`PluginAccessIndicator`, `ModScreen`, `ModVoice`, `ModImageOption`, `OverlayExtras`), theme studio
internals (`ThemeStudioCanvas`, `ThemeStudioInspector`, `ThemeStudioMediaTab`, `ThemeStudioState`,
`ThemeAssets`), `Updater`, `AppIconManager`, `LearnedBackup`, `LucideIcons`, `LongPress`, and the
scripts `BanglaPhonetic`, `Ethiopic`, `SinhalaInput`, plus `I18nEs`, `I18nExtra`.

### Files only in GenZ — features upstream does not have

A **community and marketplace product** (`CommunityApi`, `CommunityAuth`, `CommunityPosts`,
`CommunityPublish`, `CommunityReviews`, `CommunitySocial`, `CommunityUi`, `CommunitySession`,
`CommunityAccount`, `CommunityConfig`, `CommunityManage`, `CommunityModels`, `CreatorProfile`,
`CreatorProfileUi`, `DesignPost`, `PostPages`, `PostRules`, `PostsUi`, `MarketplaceQuery`,
`MarketplaceUi`, `ReviewsUi`, `ReviewRules`, `PublishRecovery`, `PublishRules`, `FavouritePages`,
`FavouritesUi`), a **theme store** (`ThemeDoc`, `ThemeStore`, `ThemeDownload`, `ThemePublishing`,
`ThemeSave`, `ThemeJson`, `ThemeStructured`, `ThemeProperty`, `ThemePresetIndex`, `ThemeHistory`,
`ThemeDraftSession`, `ThemeContentHash`, `ThemeApply`, `ThemeDetailUi`, `ThemeStudioActions`), a
**backup subsystem** (`BackupBundle`, `BackupData`, `BackupFormat`, `BackupService`, `BackupValidate`,
`BackupViewModel`), plus `UpdateClient`/`UpdateDialog`/`UpdateChecker`, `QrPayload`,
`SecureTokenStore`, `PrivacyState`/`PrivacyEffects`, `DownloadGuard`, `UndoGuard`, `ImageMagic`,
`PaletteExtractor`, `EmojiSuggest`, `WallpaperTuning`, `InlineAutofillPolicy`, `GifSearchPolicy`.

### Where the two collide

The 57 shared files are exactly where both products did their work:

| File | Upstream change (lines) |
| --- | --- |
| `ThemeStudioScreen.kt` | +3,362 / −671 |
| `Skins.kt` | +1,383 / −244 |
| `KeyboardUi.kt` | +1,107 / −170 |
| `KeyboardService.kt` | +1,085 / −413 |
| `WordPredictor.kt` | +995 / −136 |
| `ThemeUi.kt` | +811 / −659 |
| `KeyView.kt` | +792 / −199 |
| `MainActivity.kt` | +760 / −141 |

`KeyboardService.kt`, `MainActivity.kt`, `Skins.kt` and `KeyboardUi.kt` are also the files GenZ hooks
its community, theme-store, backup and updater features into. A blind copy of the upstream file would
delete those integrations and the 64 files behind them would stop compiling.

## Conclusion

This is **not a merge or a rebase**. There is no common ancestor in either tree, and the two sides
have built different products on the same base. It is a **port**: upstream's engine work has to be
re-applied into GenZ's product shell, file by file, with both sides' hooks preserved.

Estimated size: ~17.6k changed lines across 57 files, 36 new files to adopt, 64 GenZ files that must
keep compiling throughout.

## Staged plan

**Pass 1 — foundation (this branch).** Audit, inventory, branch setup. No code moved yet.

**Pass 2 — build and test plumbing.** Bring the upstream Gradle/CI pieces that are independent of the
app code (NDK/CMake config, dependency bumps, test harness), confirm the existing GenZ app still
builds and all current tests pass. This establishes a green baseline to merge into.

**Pass 3 — leaf features (low risk).** Adopt the upstream-only files that depend on little:
`I18nEs`, `I18nExtra`, `LucideIcons`, `BanglaPhonetic`, `Ethiopic`, `SinhalaInput`, `LongPress`,
`AppIconManager`, `LearnedBackup`. Each is self-contained; wire them in one at a time.

**Pass 4 — prediction and input.** `WordPredictor` (+995), `KeyView` (+792), `NeuralLM`,
`NeuralSwipe`. Behavioural, needs device testing after each step.

**Pass 5 — theming.** `ThemeStudioScreen` (+3,362), `Skins` (+1,383), `ThemeUi`, `ThemeOptions`,
`ThemeStudio*`. This is the single biggest conflict and it is where GenZ's theme store lives.

**Pass 6 — plugins.** `ScriptEngine` (+563), QuickJS runtime, `PluginScriptRuntime`, `PluginArchive`,
`PluginAccessIndicator`. Must not break the existing Rhino-based plugin engine.

**Pass 7 — shell.** `KeyboardService` (+1,085), `MainActivity` (+760), `KeyboardUi` (+1,107),
`SettingsTyping`, `SettingsSearch`. Highest risk: these hold the community/backup/updater hooks.

**Pass 8 — GL/media keyboard layers.** Last, because they are additive and can be feature-flagged off
if a device cannot handle them.

**Pass 9 — VoiceFlow.** Port `voiceflow/` (engine, models, UI, commands, history, memory,
cancellation) onto the migrated shell, with the settings page and keyboard panel integration.

**Pass 10 — regression, device testing, release.**

## Rules for every pass

1. The branch must compile and all existing tests must pass before the next pass starts.
2. No GenZ-only file may be deleted to make a merge easier.
3. The package stays `com.genz.keyboard`; upstream's `com.expressive.keyboard` is renamed, never
   adopted.
4. `signing/rotation.lineage` from the upstream archive is **not** copied: it belongs to the upstream
   Play listing, not to this app.
5. Device verification is reported separately from CI verification, always.
