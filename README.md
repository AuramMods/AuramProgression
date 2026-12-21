# AuramProgression

AuramProgression owns the single `auram` Adapt addon, XP, access rules, Dimension skills, Insight, and shared quest tasks and rewards.

Install `AuramProgression-1.0.1.jar` on both sides with AuramCore 1.0.438 or later, AuramInterface 1.0.0 or later and optional AuramAdapt 3.0.15 or later. Older releases of Core already include this functionality. See the [skill API](docs/SKILL_API.md) and [hook inventory](docs/ADAPT_MIXIN_MIGRATION.md).

Build for Minecraft 1.20.1 and Forge 47.4.10 with Java 17 and `./gradlew clean build --no-daemon`. Publish the reobfuscated `AuramProgression-<version>.jar` from `build/libs`, not a development or slim jar. Set `mod_version` in `gradle.properties` for later releases.

## Contribute a family

In your Forge mod constructor, call a separate contributor class only when `adapt` is loaded. Call `art.arcane.auramprogression.api.Families.add` once per `Family`. Use the existing `auram:<skill>` ID and an explicit order. Supply all required mod IDs. Use lambdas for installation, content, and FTB tasks so missing optional classes are not resolved before their checks. Supply discovery and proof callbacks for Origins, or `Family.NO_DISCOVERY` and `Family.NO_PROOF`.

Common setup freezes registration and orders contributors by order, then ID. Each enabled family installs once after Dimension. Adapt calls the content lambdas from the single addon. FTB tasks run only when FTB Quests is installed. An enabled family with `enablesAssets` requests the complete asset collection, including dormant skills. Put icons in the owner jar at `adapt-assets/auram/textures/gui/adaptation/<skill>/`. Use an owner class from that jar.

Origins binds its side-neutral callbacks through `OriginAccess`. Only load `ChapterAccess` with FTB Quests present. Consumers use `Families.discover` and `Families.has` without importing a provider.
