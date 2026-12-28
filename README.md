# BlueDart

**Capture the flag. Control the field. Bring your team home.**

**[Open the interactive browser visual playground](https://bluedart-visual-playground.vercel.app/)** — explore the arena, flags, scoring, carrier glow, death drops and recovery without installing Minecraft. It is a rule visualizer, not a live Minecraft server.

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

## Implemented gameplay

- Two teams with saved spawns and flag locations
- Visible banner markers at each home flag
- Proximity-based flag pickup and capture
- Carrier glow so the flag runner can be tracked
- A carried flag drops as a banner item when its carrier dies or disconnects
- The defending team can recover its dropped flag; the attacking team can pick it up again
- Dropped flags return home if left until despawn
- Players respawn at their saved team spawn while a match is running
- Configurable score limit and match winner

## Roadmap

- Arena bounds and lobby
- Team balancing and minimum-player checks
- Spectator mode and player kits
- Team roles, match events and arena setup GUI
- Multi-arena support and in-game setup GUI

## Automated checks

GitHub Actions builds with Java 21, starts a temporary Paper 1.21.11 server, verifies that BlueDart loads, and smoke-tests the main console commands. This is a startup/command check, not a full multiplayer gameplay simulation.

BlueDart is an early development build. Compatibility is targeted through the Spigot API; each server implementation and 1.21.x minor release still needs real-server testing.
