# Buckets v Spoons

A Paper plugin for a team game on a Geyser/Floodgate server, so Java and Bedrock players can play together.
Players pick a team, **Buckets** or **Spoons**, and race to deliver their item to their team's hidden deposit box.
The box counts its team's item, deletes everything put into it, and a sign next to it shows the score.

The full design and decisions are in [PLAN.md](PLAN.md).

## Requirements

- Paper 26.3 (Java 25)
- Optional: Floodgate. With it, Bedrock players get a pop-up form to pick a team.

## Build

```bash
./gradlew build
```

This needs a JDK 25 or newer (set `JAVA_HOME` if your default Java is older).
The jar is written to `build/libs/BucketsVSpoons-<version>.jar`. Copy it into the server's `plugins/` folder.

## Test locally

```bash
scripts/test-server.sh
```

This builds the jar and starts a throwaway Paper + Geyser + Floodgate server in Podman (Docker works too), with its world in `run/`.
Java players connect to `localhost:25565`, and Bedrock players to this machine on port 19132.
`scripts/test-server.sh console <command>` runs a server console command. `stop` stops the server, and `wipe` deletes the test world.

## Setting up a game (admins, `bvs.admin`)

1. Put a **barrel** or a **double chest** on bedrock. For a double chest, both halves need bedrock underneath.
2. Look at it and run `/bvs setbox buckets` (or `spoons`).
3. Look at a sign and run `/bvs setsign buckets` to make it that team's score sign.
4. Optionally, look at a pressure plate or button in the lobby and run `/bvs setjoin buckets`.
5. `/bvs info` shows the setup. `/bvs unset` removes whatever you're looking at.

To change what each team's box counts, edit `items` in `plugins/BucketsVSpoons/config.yml` and run `/bvs reload`.

## Commands

| Command | Who | What it does |
|---|---|---|
| `/bvs join [buckets\|spoons]` | everyone | Pick or switch team. With no team named, shows the team picker. |
| `/bvs score` | everyone | Show the score |
| `/bvs setbox <team>` | admin | Make the barrel or double chest you're looking at the team's box |
| `/bvs setsign <team>` | admin | Make the sign you're looking at the team's score sign |
| `/bvs setjoin <team>` | admin | Make the block you're looking at join that team when stepped on or clicked |
| `/bvs unset` | admin | Remove the box, sign or join block you're looking at |
| `/bvs team set <player> <team>` | admin | Move a player to a team |
| `/bvs score set <team> <n>` | admin | Set a team's score |
| `/bvs score reset confirm` | admin | Set both scores to 0 |
| `/bvs info` | admin | Show the setup and scores |
| `/bvs reload` | admin | Reload `config.yml` |

## License

MIT. See [LICENSE](LICENSE).
