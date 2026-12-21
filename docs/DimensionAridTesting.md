# Test D02 Arid in Auram

## Run the focused tests

Set `AURAM_ADAPT_JAR` to the production AuramAdapt build with the migration API. From the AuramProgression checkout, run:

```sh
./gradlew test --tests '*SandsightTest' --tests '*DimensionAridTest' \
  -PauramAdaptJar="$AURAM_ADAPT_JAR" --no-daemon --max-workers=2
```

Remove both `--tests` filters for the full suite. Check `build/test-results/test/` for failures and skips. The focused tests exercise Adapt preferences, prices, proof selection, rejected learn events, rank text, terrain rays, wake membership, packet encoding, fog distances, slide movement, pursuit, parry timing and scarab routes. They do not run a Forge world or render a frame.

Run the [dedicated dimension scenario](DimensionTesting.md) for the two-player packet checks. It starts a native Atum storm, checks all three ranks, disables Sandsight and unlearns it. With Ad Astra installed it moves both players to Mars, raises pressure and wind through Atmos and waits for measured blowing sand at both positions. It buys the ranks again there with the original oasis proof. Look for both `PLAYTEST D02 Atmos Mars dust` and `PLAYTEST D02 real Atum oasis`. The reduced pack without Ad Astra skips Mars. Run the client checks separately to verify what the packets look like on screen.

## Set up a playtest

Use a disposable server and two survival clients. Use matching Progression builds with the shared Adapt action and sight mixin, Atum, the pack's personal advancement files, and an Atmos build with `OverworldWeather.blowingSand`. Use the matching AuramBliss haboob shaders on one client and disable shaders on the other. Swap clients and repeat. Keep weather, gear and positions fixed for each comparison with the power off.

1. Start with a Dune player and a teammate who has not earned the proofs. Try buying each rank before entering Atum, then after arriving but before earning its proof. Both attempts must fail without spending Knowledge or Power. Repeat the arrival check with a different origin.
2. Close the Journal. Earn each proof personally in `atum:atum`. Keep the teammate outside the oasis and out of combat. Check the advancement on each player, not just the shared quest. For example, use `/execute if entity @a[name=Guide,advancements={auram:dimensions/arid/oasis=true}]` with the test player's name.
3. Check for 12 base Arid fieldwork XP per first proof. Account separately for residence XP of 5 per minute and quest rewards. Repeat the action, reopen the Journal and reconnect. Neither player should receive duplicate fieldwork XP. Shared quest progress must not unlock a teammate's purchase.
4. Buy ranks one at a time. Expect 3, 3 and 4 Knowledge before modifiers. Each held adaptation uses one Power total. Check the current and next rank text. Test Masterwork at each rank. It must not grant the next action or a fourth rank.

| Adaptation | Original purchase key | Personal proof | Advancement under `auram:dimensions/arid/` |
| --- | --- | --- | --- |
| Sandsight | `auram:arid/caravan_rations` | Enter an Atum oasis | `oasis` |
| Dune Surf | `auram:arid/sun_tempered` | Defeat a bandit such as a Brigand | `bandits` |
| Scarab Guard | `auram:arid/pharaohs_guard` | Defeat a Pharaoh | `pharaoh` |

Use **Adapt action** in Controls. The default key is `;`. Press **Alt + action** to cycle offers or **Ctrl + action** to mute the hint. Rebind it and test the same inputs. Previewing or cycling must not start a slide or windbreak.

## Sandsight

1. **I:** During an Atum sandstorm, face a two-block-high solid wall on level ground. Test at 8, 16 and 17 blocks. Keep the camera centered on the block column. The first two walls give a cover bearing. The last does not. Compare nearby visibility with the power off. The storm continues, distant sand remains and walls stay opaque. Mute *Sandsight directions* alone. The bearing disappears but nearby visibility stays.
2. **II:** With wind blowing north, stand north of an east-west wall and face south. Look for northward wind and shelter on the north side. Move to the marked spot. Expect `Sheltered`. Remove the floor there or obstruct the space. The spot must disappear. Reverse the wind and check from the opposite side. No wind data means no invented shelter or wake.
3. **III:** Try `/sandsight follow Guide` before the guide opts in, outside the team and beyond 16 blocks. Each attempt must fail. As the guide, tap the action in blowing sand or use `/sandsight lead`. A nearby teammate without Sandsight must still see normal sand until they run `/sandsight follow Guide`. Test with a vanilla team and an FTB team.
4. Walk 8 blocks downwind. The follower can see the guide inside the wake. Move more than 3 blocks sideways, upwind, behind a solid wall or more than 16 blocks from the guide. Normal visibility returns. Move the guide and cross a chunk boundary. The wake follows, stops at solid or unknown terrain and never clears the sky. Test `/sandsight stop` from each end. Leaving the team must also end sharing.
5. Repeat in actual blowing sand outside Atum, for example on Mars. Verify the local opening with AuramBliss. Without shaders, compare Atum's native fog separately. Its near plane is radial and only changes during native storms. Stock Ad Astra has no equivalent native haboob fog to lift. Check bearings and consent there even without shaders. Test clear weather, stale updates, a camera change, Blindness and Darkness. No stale opening or effect on unrelated fog should persist.

## Dune Surf

1. **I:** Build a supported sand slope with one-block drops, a level stretch and a one-block rise. Repeat on gravel and on Atum sand. Start on the edge facing downhill. Hold the action without walking, then steer by looking. Check that speed carries across the flat stretch without sinking. Release to stop propulsion. A flat start, stone, water, a cliff or a blocked landing must not start a slide.
2. **II:** Descend, cross the flat stretch and ride up the rise. Try two successive full-block rises. Only the first uses the stored gust. Descend again to recharge it. Check that release or interruption restores normal step height.
3. **III:** Put a pursuing zombie behind the rider and another off the trail. Check that the pursuer loses sight through the dust while the second can still see along an unobstructed line. Stop and let the dust expire after one second. Repeat with a Compressed Vent lane through the dust. Sight should return through the cleared path. Check that unrelated mobs can still target other players.

## Scarab Guard

1. **I:** Face a zombie or skeleton within 16 blocks. Raise a normal shield 5 to 10 server ticks before impact. Check normal shield wear, the sand burst and loss of sight of the defender for two seconds. Compare a block at 4 ticks, one at 11 ticks, an attack from behind and a second block during the eight-second cooldown. None should trigger another burst. Check the cooldown across a reconnect. Players, allies, Wardens and tagged bosses are not valid targets.
2. **II:** After a timed block, step aside and lower the shield. The double stays behind and draws the original attacker's next hit. A different mob must not consume it. A hit can break it only once. If untouched it expires after four seconds. Check for no drops, equipment transfer or lingering target.
3. **III:** Let the attacker move behind a short wall, leaving an open route. Use the double from within four blocks before it expires. Repeat with the attacker breaking it. Expect three scarabs to take an open path around cover and attempt one hit for 6 damage before defenses. Check the target's health and a nearby bystander's health. The scarabs expire within four seconds. Seal the target, deny damage or move it out of range. No hit should land through the wall or in a protected area.

## Check cleanup and existing saves

Repeat active effects while disabling the adaptation or skill, unlearning, dying, changing dimensions and disconnecting. Check for stale overlays, retained step height, stray entities and stuck targets. Test denied claims and unloaded terrain. Verify that the old hunger, hot-biome melee reduction and shield-wear bonuses no longer apply.

On a disposable copy of an old save, compare ranks, XP, proofs and Power before and after two loads. Test the shared migration's replacement and refund choices on separate copies. Confirm a second refund pays nothing. The D02 code preserves the keys. The migration UI and refund accounting require the shared upgrade path.
