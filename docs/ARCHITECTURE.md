# SharedBody architecture

Targets: Minecraft **1.21.11** (obfuscated, Mojang mappings, Java 21) and **26.3** (unobfuscated, Java 25).
Fabric Loader 0.20.1, Loom 1.19.

## Module layout (maximising shared code)

| Module | Contents | Minecraft dependency |
|---|---|---|
| `core` | Categories, assignment, distribution planner, shuffle timer, input gate. Pure Java, unit-tested. | none |
| `shared` | Mod logic written against Mojang-named APIs that are identical in both versions. Compiled *into* each version module as extra source dirs. | via version module |
| `mc-1.21.11`, `mc-26.3` | Build wiring plus `compat` classes holding anything that differs between versions. | yes |

Rule: if code compiles unchanged on both versions it lives in `shared`. Divergent code
is hidden behind a small interface in `shared` with one implementation per version module.

## Body architecture decision

Options considered:

1. **Mirror N independent players** (teleport/sync each tick) - rejected: N entities in the world, duplicate collision, damage and mob targeting.
2. **One participant's real player is the body** - rejected: vanilla movement is client-authoritative, so another participant's inputs would have to be fed through that client's prediction; ownership changes cause rubber-banding and the host can bypass restrictions locally.
3. **Connectionless server-side player (the body), participants are camera-locked viewers** - chosen.

### Chosen design

- The body is a `ServerPlayer` with a fake (no-op) connection, ticked by the server. The server computes its physics from an *input state* (`xxa`, `zza`, jump, sneak, sprint, yaw, pitch), exactly like a fake player, so it is one legitimate player to mobs, collision, combat, portals and other players.
- Each participant's real connection is put in spectator mode with `setCamera(body)`: vanilla gives position, rotation and chunk tracking with no per-tick teleporting.
- Clients capture raw input through the client's key mappings (so custom keybinds are respected) and send small **intent** packets. The server validates `owner(category) == sender`, the ownership epoch and a sequence number (`InputGate`) before touching the body.
- Ownership changes are one atomic server-side swap that bumps the epoch, clears held inputs, then notifies clients.

### Known risks (tracked, to be validated in order)

1. Ticking a connectionless `ServerPlayer` correctly in each version (movement, fall damage, portals).
2. Spectator camera first-person rendering and HUD of the body for viewers (hotbar/health need a custom status payload).
3. Inventory UI for the crafting owner: viewer's menu must be bound to the body's inventory.
4. Combined skins: vanilla clients reject non-Mojang texture URLs, so composite skins are sent as a payload and registered client-side (mod required on clients).
5. Container, vehicle and elytra interactions that assume a real connection.

## Roadmap

- M0 scaffold + `core` unit tests
- M1 two-player proof of concept on 1.21.11: body, camera lock, movement + look owned by different players
- M2 port M1 to 26.3
- M3 all seven categories, session lifecycle and commands
- M4 shuffle, HUD, persistence
- M5 skins, config UI, remaining compatibility

## Status

All roadmap items are implemented on **1.21.11** and **26.3**.

- Body: connectionless `ServerPlayer` (`BodyPlayer` + `FakeConnection`). Movement, jump, sneak, sprint come from an input state; `ActionPack` turns held attack/use into vanilla calls (entity attack, multi-tick mining through `ServerPlayerGameMode`, block placing, item use, eating).
- Inventory: each participant's `Player.inventory` and `inventoryMenu` are swapped for the body's (`ViewerLink`). Vanilla validates every click. Participants' real inventories are what `Player.save` writes, so a crash cannot duplicate items.
- Containers the body opens are redirected to the Crafting / Inventory owner (`ServerPlayerMixin`); container packets from anyone else are dropped (`PacketListenerMixin`).
- Sessions: `SessionModel` / `SessionRegistry` (pure Java) hold lobby, invites, running state, ownership epochs, shuffle timer and the reconnect window. `BodySession` applies them to the world.
- Death: `PlayerListMixin` keeps the respawned body a `BodyPlayer`; viewers rebind.
- Dimensions: viewers are teleported with the body each tick when they differ.
- Skins: `SkinComposer` (pure Java) builds a classic 64x64 skin from each region's owner (head = Looking, torso = Crafting/Inventory, right arm = Attack/Break, left arm = Place/Interact, legs = Movement and Jump/Crouch), widens slim arms, upgrades legacy skins, falls back to a colour per player. The server downloads skins only from `*.minecraft.net` and sends a PNG; the client registers a dynamic texture and `AbstractClientPlayerMixin` applies it to the body.
- Crash cleanup: linked players carry the tag `sharedbody_viewer`; on the next login they are returned to survival.

### Evidence

- `./gradlew :core:test`: 24 unit tests (distribution for 2-7 players over many shuffles, no repeat ownership, session lifecycle, leave/reconnect, timer, input gate, skin composition).
- `SelfTest` (`-Dsharedbody.selftest=true`, dev only) runs 95 checks on a real dedicated server on both versions, all passing: lifecycle and permissions, every category with owner and non-owner input, stale epoch rejection, mining, placing, attacking, eating, hotbar actions, inventory clicks through the aliased menu, shuffle with held inputs, timer, disconnect and reconnect, death and respawn, nether travel, leave, two concurrent sessions, item conservation on stop, seven players and an eighth refused.
- Real-client run on 1.21.11: a genuine client joined, received the session, owned Movement, Attack/Break and Place/Interact, and drove the body 100+ blocks with no errors in the client log.

### Not verified

- Visual correctness of the HUD, the composed skin and the first-person view (no screenshots were inspected).
- Real keyboard and mouse input beyond movement through `KeyMapping` (key reading is written against `Options` mappings; only autowalk was exercised on a real client).
- A real 26.3 client run (26.3 was verified with the dedicated-server test and compilation of the client).
- Vehicles, elytra, villager trading, enchanting, brewing and the Ender Dragon were not exercised in tests.

## Limitations

- The mod is required on the server; vanilla clients can join but get no HUD, no body status and no combined skin.
- Spectator view means no own-hand animation or first-person arm; the body's hotbar is drawn by the mod's HUD.
- Per-tick server cost of one extra `ServerPlayer` per session; skin downloads run off-thread and are cached.
- Restarting the server ends all sessions. Items inside the body are lost if the server crashes (they are not saved to disk).
- Hotbar hold-to-use items rely on the body being the one player for vanilla `isUsingItem` rules; changing the selected slot while eating cancels it as in vanilla.
- Other mods that replace `Player.inventory` or the spectator camera may conflict.

## Version differences found so far

| Area | 1.21.11 | 26.3 |
|---|---|---|
| Payload registry | `playC2S()` / `playS2C()` | `serverboundPlay()` / `clientboundPlay()` |
| Current screen | `Minecraft.screen` | `Minecraft.gui.screen()` |
| Loom plugin | `fabric-loom-remap` + Mojang mappings | `fabric-loom`, no mappings |
| Java | 21 | 25 |

Everything else in the PoC compiled unchanged from `shared`.

## Dev notes

- Test runs need `white-list=false` and `difficulty=peaceful` in `run/server.properties`; 26.3 defaults the whitelist on, and hostile mobs disturb movement checks.
- A fresh `run-client` needs `onboardAccessibility:false` in `options.txt` or the client stalls on the onboarding screen.
- `SelfTest` and `DevAutoConnect` are dev-only and will move into a dedicated test source set before release.
