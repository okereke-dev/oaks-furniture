# OaksFurniture

Custom furniture plugin for the Friendly Oaks Minecraft server (Paper, Java).

**Status: phase 1 in review.** The base system is written and has unit tests. It has not run on a server yet. Changes arrive through pull requests, so each one can be reviewed before it is merged.

## Scope

- A reloadable catalogue: model, size, collision, light, seasonal variants and click action for each piece.
- Place pieces by hand with an item, rotate them and pick them up again.
- Server pieces, such as lamp posts and the notice board, that only staff can place or remove.
- Player pieces that can be placed wherever the land claims plugin lets the player build, with a limit per area. Picking one up returns the item.
- Click actions: sit down or open a menu.

Out of scope: NPCs, pets, cosmetics and waystones.

## Phases

1. Base system and lamp posts.
2. Notice board. Quests stay in the core plugin.
3. Player furniture, starting with three or four approved models.
4. The seasonal spawn tree.

## How it works

Each piece is one item display that stores its own data, plus barrier blocks for collision and light blocks for lamps. The models come from a resource pack that is not part of this repository.

By hand:

- Right-click a block with the item to place the piece.
- Sneak and right-click it with an empty hand to turn it.
- Sneak and left-click it to pick it up and get the item back.

Server pieces can only be turned or removed with the command. Player pieces can be changed by whoever placed them, by the owner of the land and by staff. Land access is checked through the FriendlyOaksClaims plugin.

### Command

`/furniture` needs `oaksfurniture.admin` (operators by default). Placing player pieces needs `oaksfurniture.place` (everyone by default).

| Command | Use |
|---|---|
| `give <piece> [player] [amount]` | Give the item, from 1 to 64 |
| `place <piece> [variant]` | Place a piece without the item |
| `rotate [steps]` | Turn a piece, from -16 to 16 steps |
| `remove` | Remove a piece |
| `variant <piece> <variant> [all\|nearest]` | Change the look of a piece, such as its seasonal variant |
| `info` | Show the details of a piece |
| `list` | List the catalogue |
| `reload` | Read the configuration and the catalogue again |

### Files

- `config.yml`: search radius, collision retry time, limit of player pieces per chunk (0 means no limit) and messages.
- `furniture.yml`: the catalogue. It comes with one example, `plaza_lamp`, which has normal, winter and Christmas variants.
- `state.yml`: written by the plugin to remember variant changes. Do not edit it by hand.

## Building

Needs JDK 25 and Maven. `mvn package` runs the tests and creates `target/OaksFurniture.jar`.

## Not included

This repository is for source code only. Purchased models, resource pack textures, worlds, player data, credentials and real server locations stay out of it.
