# Test the eight dimension lines

Use fresh worlds only. The gameplay scenario changes terrain, stages boss fights and takes the server down when it finishes. Never put its test jar in a player instance.

## Run the tests

Use Java 17. Set `PACK` to the Auram checkout and `AURAM_ADAPT_JAR` to the matching production build with the migration API. Start in AuramProgression. The pack supplies the shared Forge test harness and the installed Create jar with its bundled Ponder library for the Dune journey.

```sh
./gradlew --max-workers=2 -I "$PACK/tests/adapt/gameplay.gradle" \
  -PauramGameplaySources="$PWD/src/gameplay/java" \
  -PauramAdaptJar="$AURAM_ADAPT_JAR" \
  test jarJar reobfJarJar reobfAdaptGameplayJar
```

Check `build/test-results/test` for the `Dimension*Test` and `SandsightTest` reports. Put matching production builds of Adapt, Adventure, Atlas, Atmos (with `OverworldWeather.blowingSand`), Interface, Magic and Tech in `CANDIDATES`. Set `PROGRESSION_JAR` to the reobfuscated production jar from `build/libs`. Run in Bash, once per scenario, to freeze the inputs before startup.

```sh
for scenario in dimensions origins; do
  snapshot=$(mktemp -d)
  cp "$CANDIDATES"/Auram{Adapt,AdventureProgression,Atlas,Atmos,Interface,MagicProgression,TechProgression}-*.jar \
    "$PROGRESSION_JAR" build/playtest/adapt-gameplay-lab.jar "$snapshot/" || exit 1
  shasum -a 256 "$snapshot"/*.jar > "$snapshot/checksums.txt"
  args=()
  for jar in "$snapshot"/Auram*.jar; do args+=(--jar "$jar"); done
  python3 "$PACK/scripts/adapt_coverage.py" --playtest "$scenario" \
    --fixture "$snapshot/adapt-gameplay-lab.jar" "${args[@]}" || exit 1
done
```

The pack script prints the temporary server path. Look for `PLAYTEST PASS` and the `DimensionIntegration` or `OriginIntegration` test XML. A normal shutdown alone is not a pass. On failure, use the phase numbers in `console.log` to find the corresponding switch cases in `DimensionIntegration`, `DimensionExpedition`, `DimensionSkies`, `DimensionDepths` or `OriginIntegration` under `src/gameplay/java/art/arcane/auram/playtest`.

For a smaller reproduction, start a disposable Forge 47.4.10 server with `-Dauram.playtest=dimensions`, all five non-vanilla dimension mods, their dependencies, the matching Auram runtime jars and the fixture. Include the pack's `data/auram/advancements/dimensions` as a datapack. This checks the loaded mods, not the full installed pack.

## What the fixture checks

Four pairs of survival players use embedded network connections. The harness supplies Knowledge and master XP, not ranks. It tries purchases before proof and on a second player without the proof. Each successful purchase checks the 3/3/4 price and the single Power reservation. Actions use the server's offered choices and input handler. The cloud jump calls the server receiver directly. No client draws the packets.

| Line | Evidence in the world or outbound packets |
| --- | --- |
| D01 Heavenly | Skyroot, Slider and Queen proofs. Check cloud collision, sprint extension and sharing. Ride a sideways gust with an elytra, turn for lift and lift a second glider. Dive, rebound once and launch a monster with a shield. |
| D02 Arid | Oasis, bandit and Pharaoh proofs. Compare two players without Sandsight, at each rank and after disabling it in Atum and on Mars. Inspect cover, lee and moving wake packets, consent and range. Check slide momentum, gust, lost pursuit, timed shield, double and swarm damage behind cover. See [Arid client checks](DimensionAridTesting.md). |
| D03 Alien | Enderman, Shulker and Dragon proofs. Count pearls before and after recall, hold, release and unsafe landing. Check steering, diving and stored lift duration. Test solo, cargo boat and consenting companion rescues, threshold, shared cooldown and totem preservation. |
| D04 Umbral | Cavern, Rockshroom and Hunter proofs. Read private outline packets and check lantern lanes, shade at rest, while moving and across a crossing, then send a shadow after two monsters. |
| D05 Hellscape | Blaze, wither skeleton and ancient debris proofs. Compare fire damage with and without saturation. Breathe fire, reject an empty furnace, smelt iron, launch off magma, share crust without replacing lava, transfer Wither and stop a skull. |
| D06 Soul | Echoing Forest, Ancient Temple and reinforced shard proofs. Count canceled and replayed events, compare timing, read map rays and moving ripples, then compare shield timing, damage and knockback against vanilla Warden sonic attacks with the power on and off. |
| D07 Earthling | Village, diamond and creeper proofs. Check private warnings, roof and rod; personal XP without opening the Journal; pick output, cooldown and stale requests after disable or unlearn; shield, doorway and occupied shelter blast protection. |
| D08 Nightowl | Naga, Alpha Yeti and Lich proofs. Use a curved dash, steer, try crossing spectral scales before and after disabling, catch cold, throw a monster into ice, then test mirror targeting, interception, healing and reflection. Try dashing in restricted Highlands and ordinary forest with progression enforced. |

Every power has an off check against a gameplay effect or packet. For example, an unpowered shield still wears down but does not blind the attacker, the disabled anchor leaves a falling traveler below the rescue threshold, and the echo scan sends neither a map nor a sound. For actions, the fixture also tries inputs offered before the toggle.

The fixture changes biomes, supplies items and creates village and temple structure starts to exercise location criteria. It puts bosses into vulnerable states and deals lethal player damage. It supplies the blast's affected block list to Forge, triggers the Warden attack directly and spawns lightning. This tests the gameplay handlers and advancement criteria, not world generation, encounter difficulty, natural storm frequency or a full survival economy.

## Origin routes

The scenarios supply saved landing coordinates, floors and biomes in disposable worlds. They do not test the natural search for a manor or airship. The dimension combat tests expire arrival protection. The origin tests first check that it stops damage, then expire it for the Hell damage tests. They check the Cloud void rule separately.

`origins` checks the Zero selection room, premature confirmation, the hold timer and Random's reveal acknowledgement. Each traveler checks their home, respawn, mode, starter gear, personal dimension skill and a paid first rank after proof. It checks that the purchase does not release travel and that a teammate cannot borrow a diamond proof.

In the full pack, Arcane, Cloud, Dune, Hell and Umbral stage family receipts, refuse an incomplete claim, then finish the last proof and check the personal FTB reward and Forge travel event. Some bosses use the kill criterion directly. The journeys stage equipment, resources and selected research or work receipts. They check the following combinations, not earning every upstream milestone or navigating the quest screen:

| Route | Check |
| --- | --- |
| Arcane | Receive Thaumic Sense after crystal research, trace a recorded missed Mana Burst with Mana Steward and dash through the forest with Serpent's Wake. |
| Cloud | Launch with Burnout Nova, check the burnout payment and catch a staged fall with Cloudstep. Confirm that reading Armara's paper alone cannot unlock Star Calendar. Record the trace with Astral's `ResearchHelper.discoverConstellation`, verify Armara is known, then buy the ranks, read a forecast and pin a ritual. Return to the Aether and test a fatal fall. |
| Dune | Use Sandsight in an Atum storm. Pin an IE core sample on a map, reject an empty station and link a cannon to a train. Send the loaded carriage over a staged Create track graph. Check that a block lands and cargo and gunpowder pay for it only after arrival. |
| Hell | Check Cinder Stomach's saturation cost, survive a lethal hit with Blood Debt and verify the LP debit and rescue window. Trace Fault Line with a supplied Perish Staff without changing the target or spending the staff. |
| Umbral | Read Gloam Sight outlines. Cross two Impact Survey bearings on a map and trace a SAG Mill output into an item conduit with Conduit Lens. |
| Aristocrat | Project two blocks with Walk the Plan for zero edit credit, circle the core with Survey Flight and sound the cellar. Check first edits at 999/1,000 and hybrid at 7,999/8,000 Roh edits. Two players reach 25,000 placements or removals separately. Check early manual work, strict tools, adjacent denials and credit after release. |
| Kitchen Sink | Sound the cellar and keep free travel. Visit the Nether alongside the released Aristocrat. Both keep their Overworld purchase but cannot buy Cinder Stomach on the Hell player's Blaze proof. |
| Random | Confirm the revealed home, personal proof and first purchase. Check the rolled travel rule after another player clears a capstone. |

## Check two clients

Use the pack guide `docs/progression/dimensions.md` for the controls, distances and cooldowns. Compare each power off and on with the same gear. Use **Alt + action** to change offers and **Ctrl + action** to mute hints. Check that normal use, shields and jumping still work. Compare shaders on and off, then exchange roles.

1. Check cloud and lava footing from both clients, including a ridden mount. Step off when the last tile expires. Try a jet pilot in the rising current.
2. Compare lantern, flame and dash lanes against the same smoke. Aim through a wall. Confirm that private lanes, outlines and Echo Map stay private, public lanes reach the second player and closing a gap stops sight. Check the direction and marker switches independently of hazard warnings.
3. In a protected area, have the owner revoke access after a preview. Try movement, targeting, assists and furnace heat again. Check the affected blocks, items and cooldowns. Repeat after unloading the target chunk.
4. Leave the dimension, die or reconnect while an effect is active. Check temporary platforms, followers, captured effects and overlays. Recheck cooldowns, personal proofs and purchases after restart. Test an ordinary lethal hit separately from a fall into the void.
