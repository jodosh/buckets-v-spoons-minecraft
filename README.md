# Buckets v Spoons

A team game plugin for Paper servers, built for crossplay with Geyser and Floodgate so Java and Bedrock players
can play together.

Players join one of two teams, **Buckets** or **Spoons**, and race to deliver their team's item to their team's
**deposit box**, hidden somewhere in the world by the admins. Teams can deliver by hand, or build hopper and
crafter factories that feed the box automatically. A sign next to each box shows the running score.

## How to play (for players)

1. **Pick a team.** When you first join you'll be asked to choose: Bedrock players get a pop-up, and Java
   players get clickable buttons in chat. You can also step on a team's pressure plate in the lobby, if the
   server has one, or type `/bvs join buckets` or `/bvs join spoons`. You can switch teams any time.
2. **Find your team's box.** The admins have hidden one box for each team: a barrel or a double chest sitting on
   bedrock, with a score sign nearby.
3. **Fill it.** Buckets score with empty buckets, and Spoons score with stone shovels (by default; the server
   may count other items). Put them in by hand, or pipe them in with hoppers and crafters.
4. **Everything in a box is deleted.** Only your team's item scores. Anything else is thrown away, so don't use
   the box for storage. Worn or damaged items count the same as new ones.
   **Shulker boxes count what's inside them**, so you can deliver a whole shulker box of your item at once. The
   shulker box itself is deleted too.
5. `/bvs score` shows the score at any time.

The boxes, the bedrock under them and the score signs can't be broken, blown up or moved by pistons. Everything
around them can be built on, so feel free to build your factory right up against your box.

## Requirements

| | Version |
|---|---|
| Server | [Paper](https://papermc.io) **26.3** (Java 25). Tested on 26.3; later versions should usually work. |
| Optional | [Floodgate](https://geysermc.org) for the Bedrock team-picker form. Without it, Bedrock players use join blocks or `/bvs join`. |

It doesn't depend on any other plugins, and it doesn't touch PvP, friendly fire or other server rules.

## Install

1. Download `BucketsVSpoons-<version>.jar` from the
   [latest release](https://github.com/jodosh/buckets-v-spoons-minecraft/releases/latest).
2. Put it in the server's `plugins/` folder and restart the server.
3. Edit `plugins/BucketsVSpoons/config.yml` if you want, then run `/bvs reload`.

## Setting up a game (admins)

Admin commands need the `bvs.admin` permission, which ops have by default.

**Quick way:** stand roughly in the middle of the play area and run `/bvs setup`. It asks whether you want to be
told where the boxes go (handy for testing) or keep them secret (for the event), then places a double chest on
bedrock for each team, 250–1,000 blocks from you in roughly opposite directions, on the surface, with a spruce
score sign about 10 blocks away. It refuses if either team already has a box. Pre-generating the world first (for
example with Chunky) makes it instant; otherwise it generates the chunks it needs in the background. In secret
mode, `/bvs info` and the server log won't show the locations either. From the server console, use
`bvs setup <show|secret> <x> <z>`.

**By hand:**

1. **Place each team's box:** a **barrel** or a **double chest**, sitting on **bedrock**. For a double chest,
   both halves need bedrock underneath. The bedrock stops hoppers underneath stealing from the box.
   Single chests aren't allowed, because someone could add a second half that isn't on bedrock.
2. **Look at the box** and run `/bvs setbox buckets` (or `spoons`). Anything already inside is cleared.
3. **Place a sign** near the box, look at it, and run `/bvs setsign buckets`. Tip: put the sign on a nearby
   block rather than on the box itself, so every side of the box is free for feeders.
4. **Optional, a lobby:** look at a pressure plate, button or sign and run `/bvs setjoin buckets`. Stepping on
   it or clicking it then joins that team.
5. `/bvs info` shows the setup, and `/bvs unset` removes whatever box, sign or join block you're looking at.

### Commands

| Command | Who | What it does |
|---|---|---|
| `/bvs join [buckets\|spoons]` | everyone | Pick or switch team. With no team named, shows the team picker. |
| `/bvs score` | everyone | Show the score |
| `/bvs setup [show\|secret]` | admin | Place both boxes and score signs automatically (see above) |
| `/bvs setbox <team>` | admin | Make the barrel or double chest you're looking at the team's box |
| `/bvs setsign <team>` | admin | Make the sign you're looking at the team's score sign |
| `/bvs setjoin <team>` | admin | Make the block you're looking at join that team when stepped on or clicked |
| `/bvs unset [team]` | admin | Remove that team's box and sign wherever they are, or the box, sign or join block you're looking at. The blocks stay as ordinary blocks. |
| `/bvs team set <player> <team>` | admin | Move a player to a team (works for offline players too) |
| `/bvs score set <team> <n>` | admin | Set a team's score |
| `/bvs score reset confirm` | admin | Set both scores to 0 |
| `/bvs info` | admin | Show the setup and scores |
| `/bvs reload` | admin | Reload `config.yml` |

| Permission | Default | Allows |
|---|---|---|
| `bvs.join` | everyone | `/bvs join`, `/bvs score` |
| `bvs.admin` | ops | everything else |

### Configuration

`plugins/BucketsVSpoons/config.yml`, reloaded with `/bvs reload`:

| Setting | Default | What it does |
|---|---|---|
| `teams.<team>.display-name` | `Buckets` / `Spoons` | Name shown in chat, the name prefix and on signs |
| `teams.<team>.color` | `aqua` / `gold` | Team colour: any Minecraft colour name |
| `teams.<team>.items` | `[BUCKET]` / `[STONE_SHOVEL]` | Item IDs that box counts. Only the type matters, so damage, enchantments and names are ignored. |
| `drain-interval-ticks` | `20` | How often the boxes are emptied and counted (20 ticks = 1 second) |
| `save-interval-seconds` | `10` | How often scores are written to disk. They're also saved on shutdown. |
| `sign-lines` | team, score, "delivered" | Four lines of [MiniMessage](https://docs.advntr.dev/minimessage/format.html) text. Placeholders: `<team>`, `<score>`, `<team_color>…</team_color>`. |
| `setup.min-distance` / `setup.max-distance` | `250` / `1000` | How far from the admin `/bvs setup` places the boxes |
| `setup.sign-distance` | `10` | How far from its box `/bvs setup` places the score sign |
| `prompt-on-join` | `true` | Ask players without a team to pick one when they join |

Game state is kept in `plugins/BucketsVSpoons/`: `data.yml` holds team choices and box, sign and join-block
locations, and `scores.yml` holds the scores. Use the commands rather than editing these files by hand.

### Performance

The plugin reads the two box inventories once a second, and redraws a sign only when its score changes. It
doesn't watch hopper transfers, scan the world, or load chunks. Any lag will come from the farms feeding the
factories (villagers, golems, tree farms), so use Paper's own entity and mob limits for that.

## Development

Building needs a **JDK 25 or newer**. Set `JAVA_HOME` if your default Java is older.

```bash
./gradlew build
```

The jar is written to `build/libs/`.

### Test server

```bash
scripts/test-server.sh
```

This builds the jar and starts a throwaway Paper + Geyser + Floodgate server in Podman (Docker works too, with
`alias podman=docker`). Its world is kept in `run/`, which git ignores. Java players connect to
`localhost:25565`, and Bedrock players to this machine on port 19132.

- `scripts/test-server.sh console <command>` runs a server console command, for example `console op <name>`.
- `scripts/test-server.sh stop` stops the server.
- `scripts/test-server.sh wipe` deletes the test world.

### Releases

To publish a release, push a version tag:

```bash
git tag v0.2.0 && git push origin v0.2.0
```

The workflow builds the jar with that version and attaches it, with a `SHA256SUMS.txt`, to a new GitHub Release.
Pull requests are compile-checked but don't produce a jar, and plain pushes to `main` don't run anything.
Dependabot opens weekly pull requests when new Paper API or Floodgate API versions come out, and the check on
each one shows whether the update still builds.

The design notes and decisions behind the plugin are in [PLAN.md](PLAN.md).

## License

MIT. See [LICENSE](LICENSE).
