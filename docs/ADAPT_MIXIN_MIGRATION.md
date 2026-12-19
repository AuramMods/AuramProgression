# Adapt mixin migration

The migration started with 60 AuramCore mixins targeting `art.arcane.adapt.*`. The groups below track
which patches became fixes, settings or API hooks in AuramAdapt. As of Core 1.0.428, six HUD and Insight
hooks remained in Core. AuramProgression now owns these six hooks. [AuramInterface](https://github.com/AuramMods/AuramInterface/blob/main/docs/ADAPT_MIXIN_MIGRATION.md)
owns the other 19 hooks for the Skills book and its presentation.

## Rules

- **Upstream-friendly AuramAdapt diffs.** New API types go in new files under `api/` (server) or
  `AdaptClientApi` (client), marked `@ApiStatus.Experimental`. Edits to existing Adapt classes are limited to
  a short call at the decision point (`if (Hooks.x(...)) ...`). Don't reformat or reorganise Adapt code.
  Genuine bugs are fixed the way upstream would fix them.
- **Register, don't patch.** AuramCore registers providers through the public API from its Adapt
  integration entry point. It never reaches into `art.arcane.adapt.engine`, `client`, `mod` or `content`
  internals for something the API covers.
- **Platform-neutral API.** Server hooks use `PlayerRef`, `Id` and `PlayerProfile`, not Forge types.
  Forge-only behaviour lives in `adapters/mod-common`.
- **No Auram defaults in Adapt.** With no AuramCore present, AuramAdapt behaves like upstream unless the
  change is a bug fix.
- **Remaining mixins are listed and justified** in the "Kept" table below.

## Build and verify

- AuramAdapt: `JAVA_HOME=$(/usr/libexec/java_home -v 25) ./gradlew -p adapters/forge -PminecraftVersion=1.20.1 build`
  (runs the full test suite, 1,385 tests at 3.0.0). The jar lands in `adapters/forge/build/1.20.1/libs/`.
- Progression and Interface pin the pack's AuramAdapt jar. To test another build, pass
  `-PauramAdaptJar=<absolute path to the AuramAdapt jar>` to both builds. Run `./gradlew clean build` in each repository.
- The AuramAdapt build needs `VolmLib` and `Wormholes` checkouts beside the repo (or `-PlocalVolmLibDirectory`,
  `-PlocalWormholesDirectory`).
- Each repo's `AdaptHookCheckTest` checks its hooks against the selected AuramAdapt jar and compares the
  compiled Adapt targets with its own Kept table.
- Boot check: install compatible Core, Interface, Atmos and Adapt jars in the Auram Prism instance, reach the title screen with no crash report and
  no `Mixin apply failed`, and confirm `Adapt core started with 79 skill(s)` once a world loads.

## Status

Legend: ☐ to do · ◐ in progress · ☑ done (AuramAdapt hook on the feature branch, AuramCore mixin deleted, both
builds and test suites pass). The boot check runs once all groups are done.

### A. Player suspension (zero dimension)
AuramAdapt: `AdaptPolicies.suspension(PlayerSuspension)` (`api/policy`). A suspended player is skipped in
`AdaptPlayer.onTick` and `XP.award`, gets an empty receipt from `PlayerSkillLine.award`, and has no usable
adaptations (`AdaptationRuntimeGuards.canUse`, `canEvaluateActiveLevel`). AuramCore:
`AdaptPolicies.suspension(ZeroAdapt::suspended)`.

Design change from the plan: policies live in `AdaptPolicies` rather than `AdaptApi.players()`, so a policy
needs no host key and survives core restarts, like ability hooks.

| Mixin | Status |
|---|---|
| `origin/ZeroAdaptTickMixin` | ☑ |
| `origin/ZeroAdaptXpMixin` | ☑ |
| `origin/ZeroAdaptAbilityMixin` | ☑ |
| `skillassign/AdaptSkillUnlockXpMixin` (suspended receipt) | ☑ |

### B. Skill assignment
AuramAdapt: `AdaptPolicies.skillAccess(SkillAccess)` with `canUse`, `canEarn`, `credits` and `alwaysListed`,
plus `SimpleSkill.omitMutationKit()`. Every policy must allow; operators and debug mode don't bypass one.

- `canUse` is checked in `SkillRuntimeGuards.hasUsePermission` and `AdaptationRuntimeGuards.hasUsePermission`.
- `canEarn` only widens access: `AdaptationGate.shouldSkipPlayer` lets gameplay XP through when the player can
  use the skill **or** a policy says they can earn it (`SkillHost.canEarn`, which still checks Adapt's
  permission node). `XP.award` keeps upstream's gate call. This replaces the re-entrant
  `checkingXpPermission` workaround.
- `credits` runs after `SkillXpEvent` listeners in `PlayerSkillLine.award`. Returning false withholds the XP,
  and AuramCore uses it to unlock a skill on its first credited XP. Every policy is asked.
- `alwaysListed` lists a skill on the skills page before progress (`SkillsGui.entries`).

AuramCore: `AuramSkills.installAccess()` registers one policy; `ManagedSkill` calls `omitMutationKit()`.

| Mixin | Status |
|---|---|
| `skillassign/AdaptSkillAccessMixin` | ☑ |
| `skillassign/AdaptAbilitySkillAccessMixin` | ☑ |
| `skillassign/AdaptGameplayXpAccessMixin` | ☑ |
| `skillassign/AdaptSkillUnlockXpMixin` (unlock on first credited XP) | ☑ |
| `skillassign/AdaptAssignedSkillsGuiMixin` | ☑ |
| `skillassign/AdaptSkillKitMixin` | ☑ |

### C. XP curve
AuramAdapt: `XpCurves.register(String, XpCurve)` (`api/xp`) and an `addonXpCurve` setting that names the
registered curve to use instead of `xpCurve`. Blank, or a name nobody registered, keeps `xpCurve`. `XP.curve()`
resolves it, and the level caches key on the resolved curve. `XpCurve.levelForXp` gets the level cap, so a
curve needs no Adapt config access. AuramCore: `AuramXpCurve.install()` registers `auram`.

Bug fix: a curve that resolves whole levels (`SKYRIM`, `WOW`, or an addon curve) always reported 0 progress
through the level. `XP.getLevelProgress` now measures it from the XP of this level and the next, for
`PlayerSkillLine.getLevelProgress` and the XP ticker (`Notifier.sendXpEarned`).

Design change from the plan: a separate `addonXpCurve` setting instead of letting `xpCurve` accept ids, since
`xpCurve` is an enum field that Adapt's config parser can't extend without the old Gson codec mixin.
**Pack config change:** `config/adapt/adapt.toml` needs `addonXpCurve = "auram"`. The old
`xpCurve = "AURAM"` now reads as the default curve.

The Bukkit `AdaptPlaceholders` edit (it uses `XP.curve()`) could not be compiled here, because the Bukkit
module can't resolve `HiddenOre:master-SNAPSHOT`. That problem predates this change.

| Mixin | Status |
|---|---|
| `adapt/AdaptXpCurveMixin` | ☑ |
| `adapt/AdaptXpCurveCodecMixin` | ☑ |
| `adapt/AdaptXpProgressMixin` | ☑ |
| `adapt/AdaptXpTickerProgressMixin` | ☑ |

### D. Bug fixes in AuramAdapt (nothing replaces them in AuramCore)

| Mixin | Fix | Status |
|---|---|---|
| `adapt/AdaptFoodSaturationMixin` | `PlayerHooks.feeding` returns vanilla's nutrition when no handler changed the clamped food level (`FoodRules`, tested) | ☑ |
| `skillassign/AdaptRealPlayerBindingMixin` | `ModPlayerRef.rebind` never replaces a real player with a fake one sharing its UUID (all three variants) | ☑ |
| `adapt/AdaptConfigWatchRootsMixin` | None needed: AuramAdapt already passes only the three sibling roots, so the mixin filtered nothing | ☑ |
| `adapt/AdaptWorldPlayerDataMixin` | None needed: Adapt 3.0 already stores per world (`<world>/adapt`, SQLite). AuramCore's `AdaptLegacyPlayerData` moves profiles from the old `<world>/data/adapt/players` before Adapt's store conversion | ☑ |
| `adapt/AdaptAbilityBadgeMixin` | Already inert: its colour constant no longer exists in AuramAdapt 3.0.0 (the soft hook was skipped at runtime) | ☑ |

### E. One-off server hooks

| Mixin | AuramAdapt | Status |
|---|---|---|
| `questadapt/AdaptPowerCapacityMixin` | `AdaptPolicies.powerBonus(PlayerSection<T>, ToIntFunction<T>)`, added in `PlayerData.getMaxPower` | ☑ |
| `adapt/AdaptLanguageHotloadMixin` | `applyLanguageUpdatesLive` setting (default true) | ☑ |
| `felling/AdaptAxesCuttingToolMixin` | `BlockBreakEvent(..., ItemRef tool)` and `tool()`; `SkillAxes` checks `e.tool()` | ☑ |
| `felling/AdaptBlockSnapshotMixin` | `ModRefs.brokenBlock(level, pos, priorState)`, a `ModBlockRef` that reports the state it broke from | ☑ |

Design changes from the plan:

- The power bonus reads from the addon's own player section, because Auram's quest power is stored there.
  This needs no `PlayerProfile` for offline data. `AdaptQuestProgress` replaces its registration whenever
  the content registers again.
- Language: one setting instead of two. With `applyLanguageUpdatesLive = false`, downloaded updates and
  newly installed locales are still written to `languages/`, and they apply on `/adapt reload` or a restart.
  **Pack config change:** `config/adapt/adapt.toml` needs `applyLanguageUpdatesLive = false` to keep Auram's
  old behaviour.
- Felling: Auram still builds the felled-block event itself, because only AuramCore knows about the other
  mod's tree feller. Adapt now supplies the tool and the pre-break block state, so no Adapt internals are
  patched.

### F. Discovery and Insight
AuramCore sets `AdaptClientApi.insightFocusTiming(new InsightFocusTiming(65, 155))`. Without this override,
Adapt uses 140 ms in both directions. The preference panel now reads the minimum ranks already carried on
each toggle choice and hides controls with no reachable choice. No new preference property or wire field is needed.

| Mixin | AuramAdapt | Status |
|---|---|---|
| `adapt/InsightHudMixin` | See Kept | Kept |
| `adapt/InsightFocusMixin` | `AdaptClientApi.insightFocusTiming(InsightFocusTiming)` | ☑ |
| `adapt/DiscoveryInsightMixin` | See Kept | Kept |
| `adapt/AdaptOverlayControlsMixin` | Use existing minimum levels for binary choices | ☑ |

### G. Knowledge on the HUD and held notifications
AuramAdapt posts `KnowledgeGrantedEvent` after a positive grant is credited. AuramCore keeps its existing Forge
packet so unmodified Adapt clients and servers don't need a new wire capability. The client forwards the packet to
`AdaptClientApi.hud().showKnowledge(...)`. Adapt measures and draws the label for both activity and pinned rows.
`holdNotificationsWhile(BooleanSupplier)` defers XP, knowledge and level-up visuals without deferring skill state.
The tracker tint moved to `AdaptTrackerTintMixin` for Group H review; it no longer handles knowledge.

| Mixin | Status |
|---|---|
| `adapt/AdaptKnowledgeGrantMixin` | ☑ |
| `adapt/AdaptKnowledgeRowMixin` | ☑ |
| `adapt/AdaptSkillTrackerMixin` | ☑ (tint remains in Group H) |
| `adapt/AdaptXpNotificationsMixin` | ☑ |

### H. Dark theme
AuramCore registers `AdaptClientApi.appearance(UiAppearance)` to select flat kit chrome and map text ARGB.
`AdaptClientApi.rendering()` identifies the HUD, HUD editor, and kit draw for Dark Mode Everywhere. It also
covers Auram's offscreen book preview. The API defaults to stock chrome and text. `PageTone.DARK` uses
Adapt's own palette and textures, so switching tones would not preserve the pack's skill-tinted pages or toasts.

| Mixin | Status |
|---|---|
| `adapt/AdaptUiThemeMixin` | Kept |
| `adapt/AdaptUiRampMixin` | Kept |
| `adapt/AdaptThemeKitMixin` | Kept |
| `adapt/AdaptChromeMixin` | ☑ |
| `adapt/AdaptTomeMixin` | ☑ |
| `adapt/AdaptTextColorsMixin` | ☑ |
| `adapt/AdaptTooltipPaletteMixin` | Kept |
| `adapt/AdaptProgressColorsMixin` | Kept |
| `adapt/AdaptHudPaintMixin` | Kept |
| `adapt/AdaptSkillAccentMixin` | Kept |
| `adapt/AdaptToastLookMixin` | Kept |
| `adapt/AdaptToastWidgetMixin` | Kept |
| `adapt/AdaptTrackerTintMixin` | Kept |
| `adapt/AdaptHudRendererMixin` | ☑ |
| `adapt/AdaptHudColorsMixin` | ☑ |
| `adapt/AdaptOverviewSearchMixin` | Kept |
| `adapt/AdaptThemedBookMixin` (paper tint) | Kept |
| `adapt/AdaptOverviewKitMixin` (dark rendering wrapper) | ☑ (overview controls remain in I) |

### I. Full-bleed book layout
AuramCore sets `AdaptClientApi.bookBodyTextScale(0.8)` for skill and adaptation descriptions, level text,
and XP guide paragraphs. Adapt marks these roles where it creates or renders them. It uses the same scale
for layout and drawing, and leaves unrelated text and the stock `1.0` scale alone.

The proposed viewport, transition, layout and reveal APIs would have to expose the mutable widget tree,
private book geometry or Forge's framebuffer. Keep those local patches instead of treating the whole layout
as an Adapt API. Reveal filtering is paired with the pack's page layout and card density and remains there.

| Mixin | Status |
|---|---|
| `adapt/AdaptBookLayoutMixin` | Kept |
| `adapt/AdaptBookClipMixin` | Kept |
| `adapt/AdaptBookBandMixin` | Kept |
| `adapt/AdaptBookDressingMixin` | Kept |
| `adapt/AdaptThemedBookMixin` (particles, wisps, flyers) | Kept |
| `adapt/AdaptOverviewPopoverMixin` | Kept |
| `adapt/AdaptBookScreenMixin` | Kept |
| `adapt/AdaptScreenMixin` | Kept |
| `adapt/AdaptOverviewKitMixin` (overview controls) | Kept |
| `adapt/AdaptScreenAccess` | Kept |
| `adapt/AdaptSkillsAccess` | Kept |
| `adapt/AdaptSkillProgressionMixin` | Kept |
| `adapt/AdaptBookDescriptionMixin` | ☑ |
| `adapt/AdaptSkillGuideTextMixin` | ☑ |
| `adapt/AdaptLevelTextMixin` | ☑ |

### Kept

Mixins that still exist after the migration, with the reason each can't be an API call.

| Mixin | Target | Reason |
|---|---|---|
| `adapt/InsightHudMixin` | `InsightHud` | Uses Minecraft's picked entity, draws Auram's world-space entity bars, and swaps in a local readout when the Auram focus channel is negotiated. A target callback alone cannot replace the render and state changes. |
| `adapt/DiscoveryInsightMixin` | `DiscoveryInsight` | Pairs with the Auram focus channel to resolve a Forge entity, check server line of sight before XP credit, and redact target details by rank. Replacing it needs a coordinated targeting and trust model for both sides, not a server hook that exposes native entity handles. |
| `adapt/AdaptHudPaintMixin` | `HudPaint` | Replaces HUD-specific slips, ink, skill accents and tracks; those painters use separate color rules from the book. Keeping it avoids exposing low-level draw roles as public API. |
| `adapt/AdaptToastLookMixin` | `ToastLook` | Sets several cached paint fields together for a toast's lead and partner hues. The cache and mutable look fields are private renderer details. |
| `adapt/AdaptToastWidgetMixin` | `ToastWidget` | Resolves lead/partner skill colors from the HUD frame for the toast look and adjusts independent flash and divider layers. A single text or paper-color override would miss these. |
| `adapt/AdaptTrackerTintMixin` | `SkillTrackerWidget` | Tints both XP and pinned row backgrounds from the live skill catalog and the row's highlight. The shared HUD paper palette has neither the skill nor the highlight. |

AuramInterface also owns two patches with non-Adapt targets: `darkmodeeverywhere/AdaptOverviewContrastMixin` reads the draw scope
from Dark Mode Everywhere; `menu/AdaptBookScissorMixin` transforms vanilla `GuiGraphics` scissors during
Auram's offscreen book capture. Neither targets `art.arcane.adapt.*`.

## Log

Record each landed step here: date, AuramAdapt commit, AuramCore commit, what was verified.

- 2026-12-03 · Group D (AuramAdapt d50b046d1, AuramCore 64c3828) · Both builds and test suites pass. Removed 5 mixins (food saturation, fake-player
  rebind, config watch roots, world player data, inert ability badge). Added `AdaptLegacyPlayerData`.
  Fixed `InsightVisibilityTest` for AuramAdapt's `AdaptationView.usage`.
- 2026-12-03 · Groups A and B (AuramAdapt 8c6c690c9) · AuramAdapt api, core, content and Forge tests pass, as do AuramCore's build
  and tests. Removed 9 mixins (3 zero-dimension, 6 skill assignment) and AuramSkills' re-entrant XP
  permission check.
- 2026-12-03 · Group C (AuramAdapt 922c1bb24) · AuramAdapt api and core tests (new `XpCurvesTest`,
  `AddonXpCurveTest`) and the Forge build pass, as do AuramCore's build and tests (new `AuramXpCurveTest`).
  Removed 4 mixins and `AdaptXpProgress`. Needs `addonXpCurve = "auram"` in the pack's `adapt.toml`.
- 2026-12-03 · Group E (AuramAdapt 8de7aaade) · The Forge build and AuramCore build and tests passed,
  including `packAdaptHookTest`. Removed 4 mixins for quest power, language reload, and felling.
  Needs `applyLanguageUpdatesLive = false` to preserve the pack's language update behaviour.
- 2026-12-03 · Group G (AuramAdapt 5939cea6a) · The Forge and AuramCore builds, hook check, and targeted
  `PlayerProfileTest` passed. Removed four mixins; retained the tracker tint separately for Group H.
- 2026-12-03 · Group F (AuramAdapt 5e1615a71) · The Forge and AuramCore builds and tests passed,
  including the hook check. Removed two mixins and kept the paired Insight focus channel patches.
- 2026-12-03 · Group H (AuramAdapt 1c61c2210) · The Forge and AuramCore builds and tests passed,
  including the steady-state HUD allocation test and hook check. Removed five mixins and the dark-rendering
  portion of the overview wrapper.
- 2026-12-03 · Group I (AuramAdapt d0cb0070d, AuramCore a7def49) · The Forge build passed with 1,395 tests. AuramCore's
  build and all 213 main tests passed, including the check that the 25 Adapt-targeting mixins match Kept.
  Removed three body-text mixins and their helper. Kept the layout and rendering patches that need native
  UI internals.
- 2026-12-03 · Prism smoke test (Minecraft 1.20.1, Forge 47.4.10) · With both built jars installed, the
  pack reached the title screen and loaded a copy of a single-player save. Adapt registered 79 skills and
  the player joined. Neither launch logged `Mixin apply failed` or produced a new crash report.
