# BlueDart

**Capture the flag. Control the field. Bring your team home.**

**[Open the interactive browser visual playground](https://bluedart-visual-playground.vercel.app/)** — explore the arena, flag pickup, captures, carrier glow and death drops without installing Minecraft. It is a browser rule visualizer, not a live Minecraft server.

BlueDart is a team-based Capture the Flag plugin for Minecraft **1.21.x**, built against the Bukkit/Spigot API for compatibility with **Spigot, Paper and Purpur**.

## Requirements

- Minecraft server 1.21.x
- Java 21
- Spigot, Paper or Purpur
- Maven 3.9+ to build from source

## Build

Run from the repository root:

```bash
mvn clean package
```

The plugin JAR is generated in `target/`. Put it into the server's `plugins/` folder and restart.

## Configure an arena

Stand at the desired locations and run:

```text
/bd setspawn red
/bd setspawn blue
/bd setflag red
/bd setflag blue
```

Players join with `/bd join auto` for automatic team balancing, or choose a side with `/bd join red` or `/bd join blue`. Start with `/bd start`.

## Player commands

| Command | Purpose |
|---|---|
| `/bd join auto` | Join the smaller team automatically |
| `/bd join <red|blue>` | Join a team if it stays balanced |
| `/bd leave` | Leave your team |
| `/bd status` | View score, team sizes and elapsed time |
| `/bd coins` | View your persistent coin balance |
| `/bd stats` | View kills, deaths, assists, captures and flag returns |
| `/bd shop` | Browse match items and team upgrades |
| `/bd buy <item>` | Buy speed, shield, golden apple, ender pearl, arrows, iron sword, bow or iron armor |
| `/bd upgrade <name>` | Buy Swift, Fortify, Power or Flag Curse with shared team credits |
| `/bd help` | Show commands |

## Admin commands

| Command | Permission | Purpose |
|---|---|---|
| `/bd setspawn <red|blue>` | `bluedart.admin` | Save a team spawn |
| `/bd setflag <red|blue>` | `bluedart.admin` | Save a team's flag location |
| `/bd start` | `bluedart.admin` | Start a match |
| `/bd stop` | `bluedart.admin` | Stop a match |

## Match features

- Red and Blue teams with automatic balancing and configurable team limits
- A live sidebar scoreboard with team scores, flag states, match timer, coins and team credits
- First to the configurable capture limit wins; a timer can end the match in a win or draw
- Banner markers at each home flag, proximity-based pickup and capture
- Carrier glow and reduced movement speed while carrying a flag
- A carried flag drops when its carrier dies, disconnects or leaves; void deaths safely return the flag home instead of spawning it below the world
- Dropped flag entities are protected against environmental damage and vanilla item aging; BlueDart's own recovery timer controls their lifetime
- Defenders can recover their dropped flag; attackers can steal it
- Dropped flags return if removed or when the configured recovery timer expires
- Respawn at the saved team spawn with temporary protection and a protected spawn radius
- Empty-team forfeit after a configurable grace period
- Persistent personal coins and rewards for kills, assists, captures and flag returns
- Item shop with Speed, Resistance, golden apples, ender pearls, arrows, iron swords, bows and iron armor
- Shared team credits earned through objectives and combat
- Swift (Speed), Fortify (Resistance) and Power (Strength) team buffs, each with two levels
- Flag Curse: after your flag has been away for the configured period, your team can spend credits to slow and weaken its carrier
- Match MVP summary and individual match statistics
- No separate kit/class selection system is implemented yet; shop purchases are independent items/effects, so kit-change edge cases are not applicable until a kit system exists

## Configuration

The first-run `config.yml` contains:

- `match.score-to-win` and `match.time-limit-seconds`: win condition and match duration
- `match.minimum-players-per-team`, `match.players-per-team` and `match.balance-teams`: team requirements and balancing
- `match.flag-pickup-radius` and `match.capture-radius`: objective distances in blocks
- `match.flag-carrier-walk-speed`: movement speed while carrying a flag
- `match.dropped-flag-return-seconds`: dropped-flag recovery timer; set to `0` to disable
- `match.spawn-protection-seconds` and `match.spawn-protection-radius`: respawn and base protection
- `match.empty-team-forfeit-seconds`: grace period before an empty team forfeits
- `match.flag-curse-unlock-seconds`: time your flag must remain away before Flag Curse can be purchased
- `economy`: player rewards, shared team credits, shop prices and team-upgrade costs

Player coin balances are stored in `plugins/BlueDart/coins.yml`.

## Automated checks

GitHub Actions builds with Java 21, starts a temporary Paper 1.21.11 server, verifies that BlueDart loads, and smoke-tests the main console commands. This confirms build and startup behavior; it is not a full multiplayer gameplay simulation.

BlueDart is still an early development build. Compatibility is targeted through the Spigot API; real multiplayer testing is still needed on Spigot, Paper and Purpur across the supported 1.21.x versions.
