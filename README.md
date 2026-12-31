# Superb Warfare Performance Fix (Unofficial Patch)

A companion patch for [Superb Warfare](https://www.curseforge.com/minecraft/mc-mods/superb-warfare) 0.8.9.2 on Minecraft 1.20.1 (Forge). It removes most of the time Superb Warfare spends working out what you are looking at, which grows with the number of mobs around you. Superb Warfare itself is still required.

## Before And After

Looking over the horde: **39 FPS** before, **102 FPS** after.

![Before, looking over the horde](curseforge/images/Before2.png)
![After, looking over the horde](curseforge/images/After2.png)

Looking at a zombie: **50 FPS** before, **103 FPS** after.

![Before, aiming at a zombie](curseforge/images/Before1.png)
![After, aiming at a zombie](curseforge/images/After1.png)

## Faster

- Every tick, whether or not you hold anything from Superb Warfare, it checks each mob along your view for a smoke grenade cloud nearby. Each check went through every mob within 8 blocks, so in a crowd the cost grew with the square of its size: 22% of the render thread in a 515-mob scene. The check now looks only at smoke clouds and gives the same answers.

## Bug Fixes

- With thermal imaging on and playerAnimator installed, a large white arm could stretch across the view. Superb Warfare draws the first-person arm a second time, white, in thermal, and sets the player model up again for it. playerAnimator keeps third-person animations off first-person arms by marking the model just before vanilla's setup, and Superb Warfare's second setup came after that mark was used up. So once a third-person animation was playing (TaCZ starts its gun poses whenever your whole body is drawn holding a gun, in the inventory or in F5), it posed the white arm. The patch marks the model again right before Superb Warfare's setup, the same way playerAnimator does, so the white arm sits where the normal arm is, as it does without playerAnimator. Nothing changes with thermal off or without playerAnimator.
- With a shader pack (Oculus) and Embeddium, stray triangles (spikes, stretched stripes in the vehicle's colours, often stuck near the crosshair) appeared around the speed boats and the A-10, AC-130, BMP-2, FH-77 and Kirov. Those models have poly meshes, which SimpleBedrockModel (bundled in Superb Warfare) draws as triangles and, with Embeddium, writes in batches through Embeddium's fast vertex path. A shader pack gives entity buffers Oculus's longer vertex layout, so each batch goes through Oculus's converter, which only converts whole groups of 4 vertices and leaves the last one to three slots unwritten while the buffer moves past them. Triangles come in threes, so most poly meshes ended with a triangle whose corners were whatever an earlier frame left in that memory. The patch lets SimpleBedrockModel's fast write go ahead only when the buffer takes the vertices as a plain copy (no shader pack); otherwise SimpleBedrockModel writes the triangles one vertex at a time, its own fallback, which Oculus fills in correctly. Nothing changes without a shader pack or without Embeddium.
- With a shader pack (Oculus) and Embeddium, a small second parachute hung beside the crosshair in first person, and a small second box near it while you held a crowbar at a vehicle container. In first person Superb Warfare draws the open parachute over your head itself, from a listener for Forge's level stage event at `AFTER_TRANSLUCENT_BLOCKS`, and the crowbar's box from another. Embeddium fires that event after each chunk layer it draws, and Oculus draws the shadow map's water and glass through the same method, with the sun's matrix, so both listeners ran twice a frame. They write into `Minecraft.renderBuffers()`, which Oculus doesn't swap for the shadow pass (it swaps only the level renderer's), so the shadow pass drawing never reached the shadow map: it waited in the main buffers and was drawn with the world, placed by the sun's matrix. The patch skips both listeners at that stage while Oculus draws shadows, using Superb Warfare's own check (`OculusCompat.isRenderingShadowPass()`, false without Oculus). The parachute's shadow is unchanged: it comes from the player's body, which the shadow pass draws with its curios. Superb Warfare's parachute for other entities (`onRenderLiving`) has the same buffer fault in principle, but only players have curio slots unless a pack gives them to other mobs, and it runs for every mob drawn, so it is left alone. Nothing changes without a shader pack.

## Option

- `hideAmmoCountOverlay` in `config/superbwarfareperformancefix-client.toml` hides the ammo count overlay shown while you hold ammo or an ammo box. Off by default.

## Vehicle Rules

For modpacks and servers: rules that say which vehicles can't fly, or don't run at all, in which dimensions and biomes. There are none by default, and then vehicles behave exactly as they do without this mod.

The rules are in `config/superbwarfareperformancefix-vehicle-rules.toml`, which is made with a short explanation in it when a world is first opened. A pack ships the file in its `config` folder, and it counts for every world, old ones too. Saving it is enough while the game runs; `/reload` works too.

No plane, helicopter or airship flies on the Moon. Tanks and cars drive there as always:

```toml
[[rule]]
vehicles = ["planes", "helicopters", "airships"]
dimensions = ["ad_astra:moon"]
off = ["flight"]
message = "There is no air on the Moon to fly in."
```

Nothing that flies does so anywhere except in the Overworld and the Nether, but drones always do:

```toml
[[rule]]
vehicles = ["flying", "!superbwarfare:drone"]
dimensions = ["*", "!minecraft:overworld", "!minecraft:the_nether"]
off = ["flight"]
```

Cars and boats don't run in the Overworld's deserts and badlands:

```toml
[[rule]]
vehicles = ["cars", "boats"]
dimensions = ["minecraft:overworld"]
biomes = ["minecraft:desert", "#minecraft:is_badlands"]
off = ["operation"]
```

| Setting | What it takes |
|---|---|
| `vehicles` | Kinds: `planes`, `helicopters`, `airships`, `drones`, `tanks`, `apcs`, `aa`, `cars`, `boats`, `artillery`, `defenses`, `special`, and `flying` for everything that flies. Entity ids (`superbwarfare:ah_6`), entity tags (`#namespace:name`) and `*` for all of them. The kinds come from the type and engine in each vehicle's own Superb Warfare data, so addons' vehicles have them too. |
| `dimensions` | Dimension ids, tags of dimension types (`#namespace:name`) and `*`. |
| `biomes` | Biome ids, biome tags and `*`. A rule needs `dimensions`, `biomes` or both; with both, both have to match. |
| `off` | `flight`: the vehicle can't take off or stay up. It can still be boarded and picked up, and a plane still rolls on its wheels. `operation`: the engine does nothing at all, on the ground and on water too. |
| `message` | What the driver is told, as text or as a lang key; `%s` is the vehicle's name. Without it, "AH-6 can't fly here." |

A `!` leaves something out of a list. A list with only `!` entries is a mistake, so that a rule never covers everything by accident: "everything except" starts with `*`. When several rules match, everything they turn off is off.

A rule with a mistake is skipped, and the log names its line and what is wrong with it. The other rules still work. An id or a tag that doesn't exist only gets a warning, since a pack may name dimensions of a mod that isn't installed.

What happens to a vehicle:

- **On the ground** an aircraft just doesn't take off. The driver is told why above the hotbar, once for each time they try.
- **In the air**, when it crosses into such a place or is loaded there, it keeps its power for 5 seconds while the pilot is warned, then loses it over 5 more. After that a plane or a helicopter can still be steered but always sinks, slowly enough to land unhurt unless the pilot dives; an airship or a drone just sinks. Leaving the place in time costs nothing; later the power comes back as slowly as it went. An autopilot (loitering) is turned off.
- **A car, tank or boat** that drives into a place where it doesn't run gets 10 seconds to turn back before it loses its power, over 5 more. It can be towed out.
- It makes no difference who drives: players, mobs, nobody, or a player with a drone's monitor. A vehicle on a tow rope is still pulled.
- Weapons aren't affected.

The server moves the vehicles, so its rules count and its file is the one that matters. It sends them to every player who has this mod, when they join and when they change. With the mod on the server only, the rules work the same, and players without it see the messages in English; their game may show a held back vehicle twitch a little, since it doesn't know about the rule. With the mod on the client only, the file does nothing on servers.

Apart from the option, the fixes and the rules you write, everything looks and plays the same.

The log has one line for each patched class, saying how many changes applied. If a Superb Warfare version changes the smoke check, the thermal arm or how vehicles move, the patch leaves that part alone and says so in the log. Without playerAnimator, the log says the thermal arm needs no fix.

## Building

Put Superb Warfare 0.8.9.2 (`superbwarfare-0.8.9.2-mc1.20.1-65d985a64-all.jar` from CurseForge) in `libs/` as `superbwarfare-0.8.9.2.jar`, playerAnimator (`player-animation-lib-forge-1.0.2-rc1+1.20.jar`) in `libs/` as it is, SimpleBedrockModel 2.5.1 (inside the Superb Warfare jar, `META-INF/jarjar/simplebedrockmodel-2.5.1-forge-mc1.20.1.jar`) as `simplebedrockmodel-2.5.1.jar`, and Embeddium 0.3.31 as `embeddium-0.3.31.jar`, then:

- `gradlew build` makes the mod in `build/libs/`.
- `gradlew verifySmoke` checks that the smoke check gives the same results before and after the patch, on generated worlds, and that Superb Warfare's smoke check is still the one the patch was written for.
- `gradlew verifyThermal` checks that Superb Warfare's thermal arm is still the one the patch was written for, in the dev and production jars. After `gradlew runData` it also checks, in the `PlayerRenderer` that Mixin exported with every mod's mixins applied, that the patch marks the model right after the arm is drawn and before Superb Warfare's thermal callback. `runData` opens no window; it needs the dev-mapped Superb Warfare and playerAnimator jars (from ForgeGradle's cache, `~/.gradle/caches/forge_gradle/deobf_dependencies/local/`, after a build) and Kotlin for Forge 4.12.0 in `run/mods/`.
- `gradlew verifyRules` checks how the rules file is read, with some twenty kinds of mistakes, and that a vehicle's tick in Superb Warfare is still the one the rules were written for, in the dev and production jars.
- `gradlew verifyJar` makes a dev-only mod with `/sbwfixverify`, which compares the patched and original smoke check on every entity in a running world, and `/sbwfixflights`, which drives real vehicles of every kind: `rules` under vehicle rules, comparing what happens with what should, and `trace` without any, writing down every tick to compare two versions digit for digit. Both need a flat world, `rules` also a flat dimension `sbwfix:moon`. Never shipped.

### Credit

This is an unofficial patch, not affiliated with Superb Warfare. [Superb Warfare](https://www.curseforge.com/minecraft/mc-mods/superb-warfare) is made by Atsuishio, Roki27, Light_Quanta and other contributors.
