# Fallen Plugin Multi-Version Testing Guide

## 🎯 Test Objective

Verify that the Fallen plugin (v1.7.8) correctly detects Minecraft version and uses:
- **Chat-based UI** on Paper 1.21.4 (pre-Dialog API)
- **Dialog/Inventory UI** on Paper 1.21.6+ (Dialog API available)

## 📋 Pre-Test Setup

### 1. Install Java 21+
```batch
java -version
```
Should show version 21 or higher.

### 2. Run Quick Setup
```batch
QUICK-START.bat
```
This will:
- Download Paper 1.21.4 and 1.21.6
- Configure both servers
- Copy the Fallen plugin to both
- Create all necessary files

## 🧪 Testing Procedure

### Server A: Paper 1.21.4 (Chat UI)

1. **Start the server**
   ```batch
   cd test-1.21.4
   start.bat
   ```

2. **Verify startup**
   - [ ] Server starts without errors
   - [ ] Look for: `[Fallen] Enabling Fallen v1.7.8`
   - [ ] Look for: `[Fallen] Dialog API not available, using chat-based UI`
   - [ ] No errors about missing dependencies

3. **Join the server**
   - Connect to `localhost:25565`
   - Use offline mode (any username)

4. **Test basic functionality**
   ```
   /forms
   ```
   - [ ] Command responds with form list
   - [ ] Shows available Fallen forms

5. **Test skill mode toggle**
   - Press `Shift + Space`
   - [ ] Skill mode toggles on/off
   - [ ] Message appears in chat

6. **Test time-based transformation**
   ```
   /time set 13000
   ```
   - [ ] Dusk transformation triggers
   - [ ] World time is used (not Covenant time)

7. **Test form selection UI** ⭐ **CRITICAL TEST**
   - Type a command that prompts form selection (if first join or `/forms select`)
   - [ ] **Chat buttons appear** (clickable text components)
   - [ ] Can click buttons to select forms
   - [ ] No inventory UI opens

8. **Check logs**
   - [ ] No errors in console
   - [ ] No warnings about missing APIs

---

### Server B: Paper 1.21.6 (Dialog UI)

1. **Start the server**
   ```batch
   cd test-1.21.6
   start.bat
   ```

2. **Verify startup**
   - [ ] Server starts without errors
   - [ ] Look for: `[Fallen] Enabling Fallen v1.7.8`
   - [ ] Look for: `[Fallen] Dialog API available, using inventory-based UI`
   - [ ] **CRITICAL**: Check if `api-version: '1.21'` is accepted by Paper 1.21.6
   - [ ] No errors about API version mismatch

3. **Join the server**
   - Connect to `localhost:25566`
   - Use offline mode (any username)

4. **Test basic functionality**
   ```
   /forms
   ```
   - [ ] Command responds with form list
   - [ ] Shows available Fallen forms

5. **Test skill mode toggle**
   - Press `Shift + Space`
   - [ ] Skill mode toggles on/off
   - [ ] Message appears in chat

6. **Test time-based transformation**
   ```
   /time set 13000
   ```
   - [ ] Dusk transformation triggers
   - [ ] World time is used (not Covenant time)

7. **Test form selection UI** ⭐ **CRITICAL TEST**
   - Type a command that prompts form selection (if first join or `/forms select`)
   - [ ] **Dialog/Inventory UI opens** (native GUI)
   - [ ] Can click items to select forms
   - [ ] No chat buttons appear

8. **Check logs**
   - [ ] No errors in console
   - [ ] No warnings about missing APIs
   - [ ] API version warning/error? (this is what we're testing)

---

## 🔍 Key Test Points

### ✅ Success Criteria

1. **Version Detection Works**
   - Plugin correctly detects Paper version
   - Appropriate UI is selected automatically
   - No manual configuration needed

2. **Chat UI (1.21.4)**
   - Form selection uses clickable chat components
   - No inventory opens for form selection
   - All text is readable and clickable

3. **Dialog UI (1.21.6+)**
   - Form selection uses inventory/dialog GUI
   - Items represent different forms
   - Can click items to select

4. **API Version Compatibility**
   - Paper 1.21.6 accepts `api-version: '1.21'` without errors
   - OR: Paper shows warning but plugin still loads and works

5. **Core Functionality**
   - Commands work on both versions
   - Skill mode works on both versions
   - Time-based transformations work on both versions
   - No Covenant dependency errors

### ❌ Failure Indicators

1. **Wrong UI Selected**
   - Chat UI appears on 1.21.6 (should be Dialog)
   - Dialog UI appears on 1.21.4 (should be Chat)

2. **API Version Rejection**
   - Paper 1.21.6 refuses to load plugin
   - Error: "Unsupported API version"
   - Plugin disabled on startup

3. **Missing Dependency Errors**
   - Errors about Covenant not found
   - Time-based features don't work

4. **UI Broken**
   - Chat buttons not clickable
   - Dialog UI doesn't open
   - Form selection doesn't work

---

## 📊 Test Results Template

Copy this to record your findings:

```
=== FALLEN PLUGIN TEST RESULTS ===
Date: ___________
Plugin Version: 1.7.8
Tester: ___________

SERVER A (1.21.4):
[ ] Server starts successfully
[ ] Plugin loads without errors
[ ] Detects version correctly: "Dialog API not available"
[ ] Chat-based UI appears for form selection
[ ] Commands work (/forms)
[ ] Skill mode works (Shift+Space)
[ ] Time transformations work
[ ] No dependency errors

SERVER B (1.21.6):
[ ] Server starts successfully
[ ] Plugin loads without errors
[ ] API version accepted: api-version: '1.21' OK/WARNING/ERROR
[ ] Detects version correctly: "Dialog API available"
[ ] Dialog/Inventory UI appears for form selection
[ ] Commands work (/forms)
[ ] Skill mode works (Shift+Space)
[ ] Time transformations work
[ ] No dependency errors

CRITICAL ISSUES:
(List any blockers here)

NOTES:
(Additional observations)
```

---

## 🌐 Public Testing with Playit.gg

If you want others to test:

1. **Download playit.gg**
   - Visit: https://playit.gg/download
   - Download Windows version
   - Place `playit.exe` in `test-servers/` folder

2. **Configure tunnels**
   ```batch
   setup-playit.bat
   ```
   - Create account/login
   - Add tunnel for port 25565 (Server A)
   - Add tunnel for port 25566 (Server B)

3. **Share addresses**
   - Playit.gg provides public addresses
   - Share with testers
   - Keep playit.exe running during tests

---

## 🐛 Troubleshooting

### "Java not found"
- Install Java 21: https://adoptium.net/
- Add to PATH or use full path in start.bat

### "Failed to download Paper"
- Check internet connection
- Manually download from: https://papermc.io/downloads/paper
- Place in test folder as `server.jar`

### "Plugin not found"
- Run `setup-server.bat` again
- Manually copy from `build/libs/Fallen-1.7.8.jar`

### "Port already in use"
- Change port in `server.properties`
- Or stop other Minecraft servers

### "Out of memory"
- Reduce `-Xmx2G` to `-Xmx1G` in start.bat
- Close other programs

---

## 📝 Expected Console Messages

### On 1.21.4 (Chat UI):
```
[Fallen] Enabling Fallen v1.7.8
[Fallen] Minecraft version: 1.21.4
[Fallen] Dialog API not available, using chat-based UI
[Fallen] Loaded X forms
[Fallen] Ready!
```

### On 1.21.6 (Dialog UI):
```
[Fallen] Enabling Fallen v1.7.8
[Fallen] Minecraft version: 1.21.6
[Fallen] Dialog API available, using inventory-based UI
[Fallen] Loaded X forms
[Fallen] Ready!
```

---

## ✅ Sign-off

After completing all tests, if everything passes:

1. Record results above
2. Take screenshots of both UIs
3. Note any warnings (even if non-critical)
4. Update README.md with findings
5. Ready for release if all critical tests pass!
