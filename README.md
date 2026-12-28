# BlueDart

**Capture the flag. Control the field. Bring your team home.**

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

Players choose a side with `/bd join red` or `/bd join blue`. Start with `/bd start`.

## Player commands

| Command | Purpose |
|---|---|
| `/bd join <red|blue>` | Join a team before the match |
| `/bd leave` | Leave your team |
| `/bd status` | View match state and score |
| `/bd help` | Show commands |

## Admin commands

| Command | Permission | Purpose |
|---|---|---|
| `/bd setspawn <red|blue>` | `bluedart.admin` | Save a team spawn |
| `/bd setflag <red|blue>` | `bluedart.admin` | Save a team's flag location |
| `/bd start` | `bluedart.admin` | Start a match |
| `/bd stop` | `bluedart.admin` | Stop a match |

## Current implementation

- Two teams with saved spawns and flag locations
- Proximity-based flag pickup and capture
- Configurable capture score limit
- Death and disconnect return a carried flag to base
- GitHub Actions build on pushes and pull requests

## Roadmap

- Physical flag items and dropped-flag recovery
- Arena bounds, lobby and respawn flow
- Team balancing and minimum-player checks
- Spectator mode and player kits
- Team roles, match events and arena setup GUI

BlueDart is an early development build. Compatibility is targeted through the Spigot API; each server implementation and 1.21.x minor release still needs real-server testing.
