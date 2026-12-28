# BlueDart

**A strategic Capture the Flag plugin for Minecraft 1.21.x.**

BlueDart targets the Bukkit/Spigot API so the same plugin JAR is designed to run on Spigot, Paper and Purpur.

## Requirements

- Minecraft server 1.21.x
- Java 21
- Spigot, Paper or Purpur
- Maven 3.9+ to build

## Build

```bash
mvn clean package
```

The plugin JAR is generated in `target/`. Copy it into the server's `plugins/` directory and restart.

## First arena setup

Stand at the desired location for each setting and run:

```text
/bd setspawn red
/bd setspawn blue
/bd setflag red
/bd setflag blue
/bd join red
/bd join blue
/bd start
```

Players can use `/bd leave` and `/bd status`. Administrators can use `/bd stop`.

The initial MVP uses proximity-based flag pickup and capture. A carrier takes the enemy flag by entering its configured location, then returns to their own flag location while their own flag is home. A carrier's flag is returned when that carrier dies or disconnects.

## Permissions

| Permission | Default | Purpose |
|---|---|---|
| `bluedart.play` | Everyone | Reserved for player actions |
| `bluedart.admin` | Operators | Configure and control matches |

## Compatibility

Compiled against Spigot API 1.21.1 and Java 21. Paper and Purpur provide Bukkit API compatibility. This is an early development build, not a production release.

## Current development status

- [x] Plugin bootstrap and command registration
- [x] Team assignment
- [x] Configurable team spawns and flag locations
- [x] Basic flag pickup, capture, scoring and win condition
- [x] Death/disconnect flag reset
- [ ] Dropped flags and manual return
- [ ] Arena boundaries and lobby flow
- [ ] Team balancing and player-count validation
- [ ] Kit/role system and GUI
- [ ] Automated integration tests
