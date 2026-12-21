# Auram skill line API

Use `AuramSkills` to declare an Adapt skill line for an Auram integration and
control who has access to it. A typical integration declares a line once and
assigns it when a player finishes the mod's first meaningful action.

## Declare a line

Call `register` from shared mod setup before the first world starts. Register
the same definitions on each installation that provides the integration. The
returned resource ID is also the ID used in FTB Quests and Adapt. Start with
one durable ID per progression line since changing the ID gives Adapt a
different line to track.

```java
import art.arcane.auram.compat.adapt.AuramSkills;
import net.minecraft.resources.ResourceLocation;

public static final ResourceLocation THAUMATURGE = AuramSkills.register(
        "thaumaturge",
        "Thaumaturge",
        "Study essentia and master arcane crafting, alchemy, and infusion.",
        ResourceLocation.parse("minecraft:book"),
        0x9367c8
);
```

The ID above is `auram:thaumaturge`. This is an example declaration. Use a
single-segment lowercase path accepted by Adapt, an item registry ID for the
icon, and a 24-bit RGB color. Identical declarations return the same ID.
Conflicting declarations and new declarations after Adapt starts throw an
exception. Register the line's adaptations separately. Assignment grants no
automatic XP.

## Add ranked adaptations

Inside the `auram` addon's `register(ContentRegistrar)` method, call
`registrar.adaptation(skillId, abilityId, factory)`. Use an ID such as
`auram:thaumaturge/thaumic_sense` and a `SimpleAdaptation` supplier that
declares its Adapt configuration, icon and rank stats. Publish names and
descriptions through the registrar's messages. Bundle 16×16 sprites under
`textures/gui/adaptation/<skill>/<ability>.png` in the registered assets.

Check native milestones through `AdaptationLearnEvent` before charging
the player. For callbacks from Minecraft or another mod, look up the live
adaptation and use its active level. Apply the mod's normal access checks
where the ability acts. See [ThaumcraftAdaptations](../src/main/java/art/arcane/auram/compat/thaumcraft/ThaumcraftAdaptations.java)
for registered ranks, milestone checks and Forge effect hooks.

## Assign or withdraw a line

Call these methods on the logical server thread with a real online
`ServerPlayer`. Use the player responsible for the action, such as the player
who completed the research. Repeated notifications for the same discovery are
safe.

```java
AuramSkills.Change result = AuramSkills.assign(player, THAUMATURGE);
boolean hasAccess = AuramSkills.isAssigned(player, THAUMATURGE);

// For an explicit reset of access or a temporary unlock.
AuramSkills.unassign(player, THAUMATURGE);
```

| Result | Meaning |
| --- | --- |
| `CHANGED` | The assignment changed and Adapt was asked to save the profile. |
| `UNCHANGED` | The player already had the requested assignment state. |
| `UNKNOWN_SKILL` | This ID was never declared through the Auram skill API. |
| `PLAYER_NOT_READY` | Adapt or the target player's profile is unavailable. Retry after the profile loads if the discovery was saved. |

An assigned line appears at level zero in Skills. Assignment itself grants no
XP, knowledge, or Power. Unassigning hides it and disables its abilities.
Reassigning or receiving new eligible XP restores access with the player's
prior progress. Adapt permissions and configuration still apply. Assignment changes are saved on the Adapt profile
and survive logouts and restarts. Callers working offline can record the
discovery in their own data and assign when that player is next online.

## Connect a chapter

Assign the line from the discovery hook to reveal it before any rewards.
The first eligible XP reward also assigns the line and credits the XP, even
if the discovery hook runs later. A knowledge reward for an unassigned line
stays claimable for later.
Level tasks count a managed line only while it is assigned. FTB Quests keeps an
already completed task in quest history. Existing Adapt skill IDs can still
be used by quest rewards and level requirements.

Use `auram:adapt_skill_xp` or `auram:adapt_knowledge` with the namespaced
`skill` field and a positive `amount`. Use `auram:adapt_skill_level` with
requirements such as `["auram:thaumaturge=5"]` for a later chapter entry.
Permanent `auram:adapt_power` rewards apply to the person's shared Power
budget.

For a new integration, verify first discovery at level zero, repeated
assignment, an XP reward after assignment, unassignment followed by
reassignment, and persistence after logging out and restarting the server.

## Gameplay XP for content skills

Use `GameplaySkillXp` from a server-side hook after a successful action
with a known player. It only rewards an available skill for a real survival
player. Awards go through Adapt's gameplay XP rules and assign the line when
XP is credited.

- `repeated(player, skill, activity, amount, windowLimit)` awards up to
  the remaining raw XP budget for that activity in the current fixed
  five-minute window. The budget is personal and persists with the profile.
- `first(player, skill, activity, milestone, amount)` gives a personal
  first-time award per durable native ID.
- `award(player, skill, activity, amount)` leaves repeat handling to the
  native system. Thaumometer scans use this to award three XP for each
  actual aspect point granted by the mod.

Use a stable activity key to identify the award in Adapt. Prefer a
native completion event or a narrow hook at the transaction's commit.
Keep anonymous machines, previews and failed operations outside the
payout. Journal rewards have their own per-player receipts. Auram chapters
collect Adapt XP, Knowledge and Power automatically. AuramProgression retries a
deferred payout once the profile and skill are ready. Use the Journal for
the main Adapt Knowledge budget and smaller one-time XP awards.

## Offer an action

Use the mod's ordinary controls when they don't conflict with normal item
use. Otherwise register one stable ID with `AdaptActions.register`. Return
`null` from the preview when the action doesn't fit the player's target or
equipment. For a visible action, return an `Offer` with a short label and
whether the player can use it now. Include the cost or remaining cooldown.
Previews run every five ticks and again at use. Don't pay, award XP, load
a chunk or change the target in a preview.

On `START`, recheck the live target, permissions, rank and resources. Return
false for a single press. Return true to receive `HOLD` each server tick.
Recheck the conditions while held. Returning false ends the action. Clear
temporary state on `STOP`, including release, timeout and player departure.
The client sends the ID and phase, never the price, rank or destination.

## Preserve an old unlock

Register a personal proof source with `LegacyUnlocks.register` before login.
Read the original milestone from the joining player. Use `LegacyUnlocks.eligible`
for the old-or-new proof check, not for assignment, arrival, permission or
equipment checks. A player can own a rank while deciding whether to keep it.
Check the active rank before applying the effect. The server keeps the first
snapshot across reconnects and retries import when the profile becomes ready.

For a last-chance save, register a read-only preview and a payment callback
with `RescueWindow`. A successful payment starts 30 seconds of recovery for
all custom saves. A failed attempt leaves the next eligible rescue available.
Use `tryRescue` for a pre-death intervention such as Void Anchor.
