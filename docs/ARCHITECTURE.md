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

## Status (M1 and M2 complete)

Proof of concept validated on **1.21.11** and **26.3**:

- Body: connectionless `ServerPlayer` (`BodyPlayer` + `FakeConnection`), movement computed server-side from input state in `applyInput()`. Mobs attack it like a normal player (a slime hit it in a 26.3 test world).
- Viewers: spectators with `setCamera(body)`; position, chunks and rotation come from vanilla. Viewers are restored (game mode, location) on stop or disconnect.
- Ownership: `InputGate` rejects non-owners, stale epochs and stale sequence numbers; verified server-side.
- Evidence:
  - `SelfTest` (`-Dsharedbody.selftest=true`) runs 25 checks on a real dedicated server for both versions; viewers there use fake connections but go through the same `SessionManager` entry points as network packets.
  - Real-client run (`-Dsharedbody.realtest=true` server, `-Dsharedbody.autowalk=true -Dsharedbody.autoconnect=host:port` client) on both versions: a real client joined, received ownership, drove the body about 72 blocks, stayed camera-locked, and a second player's look input turned the body.
- Not yet verified: real mouse capture through `MouseHandlerMixin` (it applies on both versions, but only server-side look input was exercised), real keyboard keybinds (auto-walk bypasses `KeyMapping`), HUD, and everything beyond movement and look.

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
