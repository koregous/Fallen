# Development and Testing Workflow

## 🔄 Complete Development Cycle

```
┌─────────────────────────────────────────────────────────────┐
│                    1. MAKE CODE CHANGES                      │
│              Edit files in src/main/java/...                │
└─────────────────────────────────────────────────────────────┘
                              ↓
┌─────────────────────────────────────────────────────────────┐
│              2. BUILD AND DEPLOY TO ALL SERVERS             │
│                   build-and-update.bat                      │
│                                                             │
│  → Runs: gradlew build                                      │
│  → Copies to: test-1.21.4/plugins/                         │
│  → Copies to: test-1.21.6/plugins/                         │
│  → Copies to: D:\Minecraft\Minecraft Servers\Fallen\plugins│
└─────────────────────────────────────────────────────────────┘
                              ↓
┌─────────────────────────────────────────────────────────────┐
│                   3. TEST ON BOTH VERSIONS                  │
│                                                             │
│  Test Server 1.21.4        Test Server 1.21.6              │
│  ├── start.bat             ├── start.bat                   │
│  ├── localhost:25565       ├── localhost:25566             │
│  └── Chat UI               └── Dialog UI                   │
└─────────────────────────────────────────────────────────────┘
                              ↓
┌─────────────────────────────────────────────────────────────┐
│                    4. VERIFY BOTH WORK                      │
│  ✓ Plugin loads            ✓ Correct UI appears            │
│  ✓ Commands work           ✓ No errors in console          │
└─────────────────────────────────────────────────────────────┘
                              ↓
┌─────────────────────────────────────────────────────────────┐
│              5. DEPLOY TO PRODUCTION (optional)             │
│                                                             │
│  Option A: Already deployed by build-and-update.bat        │
│  Option B: update-production-server.bat (manual)           │
└─────────────────────────────────────────────────────────────┘
```

## 📝 Command Reference

### Development Commands

| Command | Purpose | When to Use |
|---------|---------|-------------|
| `build-and-update.bat` | Build plugin + update all servers | After code changes (most common) |
| `update-all-servers.bat` | Copy latest build to all servers | Build already done, just deploy |
| `update-production-server.bat` | Update production only | Test successful, update prod |

### Test Server Commands

| Command | Purpose | Location |
|---------|---------|----------|
| `QUICK-START.bat` | Setup both test servers | First time setup |
| `test-1.21.4\setup-server.bat` | Setup server A only | Individual setup |
| `test-1.21.6\setup-server.bat` | Setup server B only | Individual setup |
| `test-1.21.4\start.bat` | Run server A | Testing |
| `test-1.21.6\start.bat` | Run server B | Testing |

### Network Commands

| Command | Purpose | When to Use |
|---------|---------|-------------|
| `setup-playit.bat` | Configure public access | Want others to test |

## 🎯 Common Scenarios

### Scenario 1: "I just fixed a bug"

```batch
cd D:\Minecraft\Projects\Fallen\test-servers
build-and-update.bat
```

Then test on both servers.

### Scenario 2: "I want to test without rebuilding"

```batch
update-all-servers.bat
```

Uses existing build in `../build/libs/`.

### Scenario 3: "Setup test servers for the first time"

```batch
QUICK-START.bat
```

Then:
```batch
cd test-1.21.4
start.bat
```

In another terminal:
```batch
cd test-1.21.6
start.bat
```

### Scenario 4: "Update production server only"

```batch
update-production-server.bat
```

Creates backup automatically.

### Scenario 5: "Let others test remotely"

1. Setup playit.gg (one-time):
   ```batch
   # Download playit.exe to test-servers folder
   setup-playit.bat
   ```

2. Configure tunnels in playit.gg web UI:
   - Tunnel 1: Minecraft Java → localhost:25565
   - Tunnel 2: Minecraft Java → localhost:25566

3. Share the public addresses

Note: Production server already has playit.gg configured!

## 🔍 Verification Checklist

After running `build-and-update.bat`:

### Test Server 1.21.4 (Chat UI)
- [ ] `cd test-1.21.4 && start.bat`
- [ ] Connect to localhost:25565
- [ ] Run `/forms` command
- [ ] Check form selection uses **chat buttons**
- [ ] Check console: "Dialog API not available"
- [ ] No errors in console

### Test Server 1.21.6 (Dialog UI)
- [ ] `cd test-1.21.6 && start.bat`
- [ ] Connect to localhost:25566
- [ ] Run `/forms` command
- [ ] Check form selection uses **dialog/inventory UI**
- [ ] Check console: "Dialog API available"
- [ ] Check console: `api-version: '1.21'` accepted?
- [ ] No errors in console

### Production Server
- [ ] Stop server if running
- [ ] Check `plugins/Fallen.jar` updated
- [ ] Check `plugins/Fallen.jar.backup` exists
- [ ] Start server
- [ ] Join and test basic functionality
- [ ] Check console for successful load

## 🚨 Troubleshooting

### "Build failed"
```
Error: Build failed
```
**Fix:** Check console for compilation errors, fix code, try again.

### "No Fallen jar found"
```
Error: No Fallen jar found in ..\build\libs\
```
**Fix:** Run `gradlew build` from project root first.

### "Server won't start"
```
Error: Unable to access jarfile server.jar
```
**Fix:** Run `setup-server.bat` in that test server folder first.

### "Plugin not loading"
```
[Server] Unknown command. Type "/help" for help.
```
**Fix:** 
1. Check `plugins/` folder has `Fallen.jar`
2. Check console for load errors
3. Try `update-all-servers.bat` again

### "Port already in use"
```
Error: **** FAILED TO BIND TO PORT!
```
**Fix:**
- Stop other Minecraft servers
- Or change port in `server.properties`

## 📊 Server Comparison

| Feature | test-1.21.4 | test-1.21.6 | Production |
|---------|-------------|-------------|------------|
| Paper Version | 1.21.4 (latest) | 1.21.6 (latest) | 26.2 (1.21.6) |
| Port | 25565 | 25566 | 25565 |
| UI Mode | Chat Buttons | Dialog/Inventory | Dialog/Inventory |
| RAM | 2GB | 2GB | 12GB |
| Online Mode | Offline | Offline | Offline |
| Purpose | Test chat UI | Test dialog UI | Live server |
| Playit.gg | Manual setup | Manual setup | Already setup |

## 💡 Pro Tips

1. **Keep servers running during development**
   - Use `/reload confirm` to reload plugin changes
   - Faster than restarting entire server

2. **Test on both versions before production**
   - Critical to ensure UI detection works
   - Prevents version-specific bugs

3. **Use build-and-update.bat for most changes**
   - One command does everything
   - Ensures consistency across all servers

4. **Check console logs always**
   - Errors may not appear in-game
   - Look for "Dialog API" detection messages

5. **Backup before major changes**
   - `update-production-server.bat` does this automatically
   - Manual backups recommended for data folders

## 🎓 Learning Path

### Beginner
1. Run `QUICK-START.bat` to setup
2. Use `test-1.21.4\start.bat` to test
3. Connect and try commands

### Intermediate  
1. Make code changes
2. Run `build-and-update.bat`
3. Test on both servers
4. Verify both UIs work

### Advanced
1. Setup playit.gg for remote testing
2. Use production server for live testing
3. Create custom test scenarios
4. Monitor console logs for issues

---

**Ready to develop!** Start with `build-and-update.bat` after making changes.
