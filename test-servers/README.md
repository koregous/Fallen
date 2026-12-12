# Fallen Plugin Test Servers

## Overview

This directory contains two test servers to verify multi-version compatibility:

- **test-1.21.4/** - Paper 1.21.4 (Java 21) - Tests chat-based form selection
- **test-1.21.6/** - Paper 1.21.6 (Java 21+) - Tests dialog UI form selection

## Quick Start

### Option 1: Update All Servers (After Building)

If you've already built the plugin and want to update all servers:
```batch
update-all-servers.bat
```
This updates test servers AND the production server at:
`D:\Minecraft\Minecraft Servers\Fallen (Paper)`

### Option 2: Fresh Test Server Setup

1. **Setup both test servers**
   ```batch
   QUICK-START.bat
   ```

2. **Start testing**
   - `test-1.21.4\start.bat` (port 25565)
   - `test-1.21.6\start.bat` (port 25566)

### Option 3: Update Production Server Only

```batch
update-production-server.bat
```

### Option 4: Public Testing with Playit.gg

The production server already has playit.gg configured.

For test servers:
1. Download playit.gg from: https://playit.gg/download
2. Place `playit.exe` in this directory
3. Run `setup-playit.bat` to configure tunnels

## Test Checklist

### Server A (1.21.4) - Expected Behavior
- [ ] Server starts without errors
- [ ] Plugin loads successfully
- [ ] `/forms` command works
- [ ] Shift+Space toggles skill mode
- [ ] Transform at dusk works (`/time set 13000`)
- [ ] **Form choice uses CHAT BUTTONS** (clickable text components)
- [ ] Night timing follows world time (no Covenant dependency)

### Server B (1.21.6) - Expected Behavior
- [ ] Server starts without errors
- [ ] Plugin loads successfully (api-version: '1.21' accepted)
- [ ] `/forms` command works
- [ ] Shift+Space toggles skill mode
- [ ] Transform at dusk works (`/time set 13000`)
- [ ] **Form choice uses DIALOG UI** (native inventory GUI)
- [ ] Night timing follows world time (no Covenant dependency)

## Known Considerations

1. **API Version**: Plugin uses `api-version: '1.21'` - testing if Paper 1.21.6 accepts this
2. **Dialog UI**: Only available in 1.21.2+ with Paper/Spigot's Dialog API
3. **Java Versions**: Both servers work with Java 21+

## Files Structure

```
test-servers/
├── README.md                        (this file)
├── TESTING-GUIDE.md                 (detailed test procedures)
├── SUMMARY.md                       (quick reference)
├── QUICK-START.bat                  (setup both test servers)
├── update-all-servers.bat           (update test + production)
├── update-production-server.bat     (update production only)
├── setup-playit.bat                 (configure playit tunnels)
├── playit.exe                       (download separately)
├── .gitignore                       (exclude server files)
├── test-1.21.4/
│   ├── setup-server.bat             (download Paper 1.21.4)
│   ├── start.bat                    (start server)
│   └── server.jar                   (created by setup)
└── test-1.21.6/
    ├── setup-server.bat             (download Paper 1.21.6)
    ├── start.bat                    (start server)
    └── server.jar                   (created by setup)
```

## Utility Scripts

### update-all-servers.bat
Updates the plugin on:
- test-1.21.4 test server
- test-1.21.6 test server  
- Production server (`D:\Minecraft\Minecraft Servers\Fallen (Paper)`)

Always uses the **latest** build from `../build/libs/Fallen-*.jar`

### update-production-server.bat
Updates only the production server, with:
- Server running detection
- Automatic backup (Fallen.jar.backup)
- Automatic rollback on failure

### QUICK-START.bat
One-click setup for both test servers:
- Downloads Paper jars
- Configures server.properties
- Copies latest plugin build
