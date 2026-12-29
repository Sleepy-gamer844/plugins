# SleepyEmpire (Paper 26.3, Java 25)

## Get the jar
- **No PC tools:** make a GitHub repo, upload everything in this folder (keep the `.github` folder), open the Actions tab, run "build", download the artifact.
- **On a PC:** install JDK 25 and Gradle 9.1+, run `gradle jar`, find it in `build/libs/`.

## Install
1. Put the jar in `plugins/`, start the server.
2. Wait for the "Downloaded ... RESTART" messages, then restart.
3. Stand at spawn: `/setspawn`
4. Look at a chest: `/crate set vote`, then `/crate give <name> vote 3`
5. Edit `plugins/SleepyEmpire/config.yml`, then `/sereload`
