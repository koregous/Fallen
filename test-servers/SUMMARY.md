# Test Server Setup - Summary

## 📁 What Was Created

```
D:\Minecraft\Projects\Fallen\test-servers/
├── README.md                        # Overview and structure
├── TESTING-GUIDE.md                # Detailed test procedures
├── SUMMARY.md                      # This file
├── QUICK-START.bat                 # Setup both test servers
├── build-and-update.bat            # Build + update all servers
├── update-all-servers.bat          # Update all with latest build
├── update-production-server.bat    # Update production only
├── setup-playit.bat                # Playit.gg configuration
├── .gitignore                      # Git exclusions
│
├── test-1.21.4/                    # Paper 1.21.4 (Chat UI)
│   ├── setup-server.bat            # Download Paper & setup
│   └── start.bat                   # Launch server
│
└── test-1.21.6/                    # Paper 1.21.6 (Dialog UI)
    ├── setup-server.bat            # Download Paper & setup
    └── start.bat                   # Launch server
```

## 🚀 Quick Start Workflows

### 🔨 Development Workflow (Most Common)

**After making code changes:**
```batch
cd D:\Minecraft\Projects\Fallen\test-servers
build-and-update.bat
```
This will:
1. Build the plugin with Gradle
2. Update test-1.21.4 server
3. Update test-1.21.6 server
4. Update production server
5. Ready to test!

### 🧪 First-Time Test Setup

```batch
cd D:\Minecraft\Projects\Fallen\test-servers
QUICK-START.bat
```
Then start servers:
```batch
# Terminal 1
cd test-1.21.4
start.bat

# Terminal 2  
cd test-1.21.6
start.bat
```

### 🚀 Update Production Only

```batch
update-production-server.bat
```
Includes:
- Automatic backup
- Server running detection
- Rollback on failure

### 📦 Update All Servers (Without Rebuilding)

```batch
update-all-servers.bat
```
Uses latest build from `../build/libs/`

## 🎯 What to Test

### Critical Tests

1. **Version Detection**
   - Does plugin detect the correct Paper version?
   - Is the right UI selected automatically?

2. **UI Functionality**
   - **1.21.4**: Chat buttons appear for form selection
   - **1.21.6**: Dialog/Inventory GUI appears for form selection

3. **API Compatibility**
   - Does Paper 1.21.6 accept `api-version: '1.21'`?
   - Are there warnings or errors?

### Standard Tests

- `/forms` command works
- Shift+Space toggles skill mode
- Dusk transformation at `/time set 13000`
- No Covenant dependency errors

## 📊 Expected Outcomes

### ✅ Success

- Both servers start without errors
- Plugin loads on both versions
- **1.21.4**: Chat UI for forms
- **1.21.6**: Dialog UI for forms
- All core features work
- No dependency errors

### ⚠️ Potential Issues

1. **API Version Warning**: Paper 1.21.6 may warn about `api-version: '1.21'` but still load
   - **Impact**: Cosmetic only if plugin works
   - **Fix**: Update to `api-version: '1.21.6'` if needed

2. **UI Detection Failure**: Wrong UI appears on a version
   - **Impact**: Critical - version detection broken
   - **Fix**: Debug version checking code

3. **Plugin Load Failure**: Plugin doesn't load on 1.21.6
   - **Impact**: Critical - incompatible
   - **Fix**: May need separate builds per version

## 📝 Recording Results

Use the template in `TESTING-GUIDE.md` to record your findings.

Key information to capture:
- Server version
- Plugin loads? (yes/no)
- Correct UI? (yes/no)
- API warnings/errors
- Feature functionality
- Console errors

## 🔄 Next Steps After Testing

### If All Tests Pass ✅
1. Document any warnings (even if non-critical)
2. Take screenshots of both UIs
3. Update main README.md
4. Tag version 1.7.8
5. Release!

### If Tests Fail ❌
1. Document exact failure mode
2. Check console logs for errors
3. Verify which version(s) fail
4. Debug and fix issues
5. Rebuild and re-test

### If API Version Warning ⚠️
1. Test if plugin actually works despite warning
2. If works: Document warning, ship anyway
3. If broken: Update `api-version` and rebuild
4. Consider if separate builds per version are needed

## 💡 Tips

- **Keep servers separate**: Don't mix their files
- **Check console logs**: Most issues show there first
- **Test incrementally**: Basic features → UI → Advanced features
- **Document everything**: Screenshots help debug later
- **Ask for help**: If stuck, share console logs and screenshots

## 🎮 Server Details

| Feature | Server A (1.21.4) | Server B (1.21.6) |
|---------|-------------------|-------------------|
| Port | 25565 | 25566 |
| Paper Version | 1.21.4 (latest) | 1.21.6 (latest) |
| Expected UI | Chat Buttons | Dialog/Inventory |
| Java Required | 21+ | 21+ |
| RAM Allocated | 2GB | 2GB |
| Online Mode | Disabled | Disabled |

## ❓ Questions?

Refer to:
- `TESTING-GUIDE.md` - Detailed procedures
- `README.md` - Structure overview
- Console logs - Error details
- Paper docs - https://docs.papermc.io/

---

**Ready to test!** Run `QUICK-START.bat` to begin.
