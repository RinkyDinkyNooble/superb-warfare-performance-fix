## 1.2.1 (2026-12-30)

- Fixed: with a shader pack, a small second parachute no longer hangs beside the crosshair in first person. The same goes for a small copy of the red or green box shown while you hold a crowbar at a vehicle container. Client only; nothing changes without a shader pack.

## 1.2.0 (2026-12-25)

- Added: vehicle rules for modpacks and servers. A rule says which vehicles can't fly, or don't run at all, in which dimensions and biomes: all planes on the Moon, everything that flies outside the Overworld, cars in deserts. Vehicles can be named one by one, by tag or by kind (planes, helicopters, airships, drones, tanks, boats and so on), addons' vehicles included.
- An aircraft that flies into such a place isn't dropped: its pilot is warned, then the power fades and it glides or sinks to the ground. Drivers are told why, in the pack's own words if it has some.
- There are no rules by default, and then nothing changes. They go in **config/superbwarfareperformancefix-vehicle-rules.toml**, which explains how to write them.
- The rules count on the server. Players without this mod can join, but vehicles that are held back move more smoothly for players who have it.

## 1.1.1 (2026-11-15)

- Fixed: with a shader pack and Embeddium, stray spikes and stretched stripes, often stuck near the crosshair, no longer appear around Superb Warfare's speed boats and a few other vehicles (A-10, AC-130, BMP-2, FH-77, Kirov). Client only; nothing changes without a shader pack.

## 1.1.0 (2026-10-21)

- Fixed: with thermal imaging on, a large white arm no longer stretches across the view when playerAnimator is installed (TaCZ's third-person gun poses). The fix is on the client and only applies with playerAnimator installed.

## 1.0.0 (2026-10-13)

First version, for Minecraft 1.20.1, Forge 47 and Superb Warfare 0.8.9.2.

- Faster: Superb Warfare's smoke check looks only at smoke clouds instead of every entity within 8 blocks, with the same results. It runs on every mob along your view each tick.
- Added: a client option to hide the ammo count overlay (shown by default).
- Works on the client, the server, or both; they don't have to match.
