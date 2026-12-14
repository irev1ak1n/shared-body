# SharedBody

Two to seven players control **one** Minecraft character. The controls are split into seven
categories and each category has exactly one owner at a time. The owners change at random
every few minutes.

Fabric mod for **Minecraft 1.21.11** and **26.3**. It must be installed on the server. Clients
without the mod can still join, but they see a plain spectator view and no HUD or combined skin.

## Control categories

| Category | What it covers |
|---|---|
| Movement | walking, strafing, sprinting |
| Jump / Crouch | jumping, sneaking, swimming up, dismounting |
| Looking | where the body looks |
| Crafting / Inventory | inventory screen, crafting, containers, armor and equipment |
| Attack / Break | hitting entities and mining blocks |
| Hotbar | slot selection, scrolling, swapping hands, dropping items |
| Place / Interact | placing blocks, using items, eating, shields, bows, doors, chests |

Starting split: 2 players 3+4, 3 players 2+2+3 or 1+3+3, 4 players 1+2+2+2 or 1+1+2+3,
5 players 1+1+1+2+2 or 1+1+1+1+3, 6 players 1+1+1+1+1+2, 7 players one each. Each shuffle picks a
new split and avoids giving anyone a category they just had.

## Commands

| Command | Who | |
|---|---|---|
| `/sharedbody create [name]` | anyone | new session, you are the host |
| `/sharedbody invite <player>` | host | |
| `/sharedbody join <session>` | invited | |
| `/sharedbody leave` | member | |
| `/sharedbody start` | host | needs 2 to 7 players |
| `/sharedbody stop` | host | |
| `/sharedbody shuffle` | host | redistribute now |
| `/sharedbody timer <minutes>` / `timer off` | host | automatic shuffle, default 10 |
| `/sharedbody controls` | member | who controls what |
| `/sharedbody status` | anyone | |
| `/sharedbody help` | anyone | |

Server operators (permission level moderator) may use the host-only commands on their own session.

## How it works

The body is a real server-side player with no network connection, so mobs, collision, combat,
portals and other players treat it as an ordinary player. Participants are spectators locked
to the body's camera, so vanilla supplies position, rotation and chunks. Clients send only
key intent; the server checks owner, ownership epoch and sequence number for every packet.
Details and measured results: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Inventory and state policies

- The body starts empty. Participants' own inventories are not touched and are what gets saved.
- While linked, every participant's inventory screen edits the body's inventory. Screens the body opens (chests, villagers, horses) appear for the Crafting / Inventory owner.
- When a session ends, the body's items are shared between the participants. Whatever does not fit drops at their feet. `endInventoryPolicy: DROP` drops everything at the body.
- Body death follows vanilla rules; the body respawns after three seconds and the session continues.
- A participant who disconnects loses their categories to the others and may return within `reconnectGraceSeconds`. Below two players the session ends.

## Configuration

`config/sharedbody.json` (server): `shuffleMinutes`, `leavePolicy`, `endInventoryPolicy`, `reconnectGraceSeconds`.
`config/sharedbody-client.json` (client): HUD visibility, other players' controls, body status bar, HUD position.
Keys: F7 toggles the HUD, F8 toggles other players' controls (rebindable in Controls).
There is no in-game config screen yet; it would need Mod Menu or Cloth Config as an extra dependency.

## Building

```
./gradlew build            # both versions
./gradlew :core:test       # unit tests
```

Needs JDK 25 to build; 1.21.11 output targets Java 21.

## Known limitations

See "Limitations" in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).
