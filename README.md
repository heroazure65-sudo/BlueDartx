# BlueDart

**Capture the flag. Control the field. Bring your team home.**

**[Open the interactive browser visual playground](https://bluedart-visual-playground.vercel.app/)** — explore the arena, flags, scoring, carrier glow, death drops and recovery without installing Minecraft. It is a rule visualizer, not a live Minecraft server.

BlueDart is a fast team-based Capture the Flag plugin for Minecraft **1.21.x**, built against the Bukkit/Spigot API for compatibility with **Spigot, Paper and Purpur**. The gameplay direction takes inspiration from polished Minecraft minigame servers: clear team identity, readable match information, quick feedback and balanced teams.

## Requirements

- Minecraft server 1.21.x
- Java 21
- Spigot, Paper or Purpur
- Maven 3.9+ to build from source

## Build

Run from the repository root:

\`\`\`bash
mvn clean package
\`\`\`

The plugin JAR is generated in \`target/\`. Put it into the server's \`plugins/\` folder and restart.

## Configure an arena

Stand at the desired locations and run:

\`\`\`text
/bd setspawn red
/bd setspawn blue
/bd setflag red
/bd setflag blue
\`\`\`

Players join with \`/bd join auto\` for automatic team balancing, or choose a side with \`/bd join red\` or \`/bd join blue\`. Start with \`/bd start\`.

## Player commands

| Command | Purpose |
|---|---|
| \`/bd join auto\` | Join the smaller team automatically |
| \`/bd join <red|blue>\` | Join a team if it stays balanced |
| \`/bd leave\` | Leave your team |
| \`/bd status\` | View score, team sizes and elapsed time |
| \`/bd help\` | Show commands |

## Admin commands

| Command | Permission | Purpose |
|---|---|---|
| \`/bd setspawn <red|blue>\` | \`bluedart.admin\` | Save a team spawn |
| \`/bd setflag <red|blue>\` | \`bluedart.admin\` | Save a team's flag location |
| \`/bd start\` | \`bluedart.admin\` | Start a match |
| \`/bd stop\` | \`bluedart.admin\` | Stop a match |

## Match features

- Red and Blue teams with automatic balancing and configurable team limits
- A live sidebar scoreboard with team scores, flag states and match timer
- Action-bar updates for your own flag and the enemy flag
- A configurable five-minute match timer, with a winner or draw when time expires
- Configurable score limit (first to three by default)
- Banner markers at each home flag
- Proximity-based flag pickup and capture
- Carrier glow, pickup sounds and capture effects
- A carried flag drops when its carrier dies, disconnects or leaves
- Defenders can recover their dropped flag; attackers can steal it
- Dropped flags return home if left until despawn
- Players respawn at their saved team spawn during an active match
- Temporary spawn protection and a protected spawn radius to reduce spawn-killing
- Flag carriers move more slowly and regain their previous movement speed when the flag is dropped or returned
- Dropped flags are recovered automatically if their item is destroyed or the configured recovery timer expires
- Matches end if one team has no online players for the configured forfeit grace period
- Persistent player coins, kill/assist/capture/return rewards and a configurable item shop
- Shared team credits earned through objectives and combat
- Three purchasable team upgrades: Swift (Speed), Fortify (Resistance) and Power (Strength), each with two levels
- Post-match top-player summary and per-player match statistics

## Configuration

The first-run \`config.yml\` contains the main match settings:

- \`score-to-win\`: captures needed to win
- \`time-limit-seconds\`: match duration; use \`0\` for no timer
- \`minimum-players-per-team\`: required players on each side before starting
- \`players-per-team\`: team capacity; use \`0\` for no limit
- \`balance-teams\`: prevent teams from becoming uneven
- \`sidebar-enabled\`: enable or disable the in-game HUD
- \`flag-pickup-radius\` and \`capture-radius\`: objective distances in blocks

## Automated checks

GitHub Actions builds with Java 21, starts a temporary Paper 1.21.11 server, verifies that BlueDart loads, and smoke-tests the main console commands. This is a startup/command check, not a full multiplayer gameplay simulation.

BlueDart is still an early development build. Compatibility is targeted through the Spigot API; real multiplayer testing is still needed on Spigot, Paper and Purpur across the supported 1.21.x versions.
