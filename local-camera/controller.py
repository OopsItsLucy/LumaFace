from pathlib import Path

# Apply focused, single-match edits to the pinned upstream sources. Refuse
# changes in the input structure so an upgrade cannot silently undo pairing.
src = Path("PicoET-Enhance/camera-source/camera_service.cpp").read_text()


def once(a, b):
    global src
    assert src.count(a) == 1, a
    src = src.replace(a, b)


# Keep all upstream lifespan checks, IPC identity and stop verification.
once(
    'bool enabled(){return read(state_root+"/camera.enabled")=="1\\n";}',
    """// LumaFace arms the adapter only for a verified local APK. With no
// authenticated consumer the daemon takes no camera lease or image.
bool enabled(){return !read(state_root+"/lumaface.uid").empty();}""",
)
for key in ("results", "eyes"):
    once(
        "bool " + key + '_enabled(){return read(state_root+"/camera.' + key + '")=="1\\n";}',
        "bool " + key + "_enabled(){return false;}",
    )
once(
    "    const bool eyes_action=",
    r"""    if(action=="status" || action=="off" || action=="on" || action.rfind("results-",0)==0 || action.rfind("eyes-",0)==0) {
        // Original panel is for tuning only. Never show an active LAN server
        // or modify an old installation's network preferences.
        bool denied=action=="on" || action=="results-on" || action=="eyes-on";
        std::printf("version=1\nenabled=0\nonline=0\nstate=off\naddress=\nerror=%s\nmouth.clients=0\neye_left.clients=0\neye_right.clients=0\nresults.enabled=0\nresults.online=0\nresults.clients=0\neyes.enabled=0\neyes.online=0\neyes.clients=0\n",denied?"local_only":"");
        return denied?1:0;
    }
    const bool eyes_action=""",
)
Path("local-camera/controller.cpp").write_text(src)

daemon = Path("PicoET-Enhance/camera-source/daemon.cpp").read_text()
assert daemon.count("    --image.in_use;") == 1
daemon = daemon.replace(
    "    --image.in_use;",
    """    // Clear our consumed pixels before handing the slot back to the producer.
    std::memset(image.slots[index].pixels,0,sizeof(image.slots[index].pixels));
    --image.in_use;""",
)
Path("local-camera/daemon.cpp").write_text(daemon)
