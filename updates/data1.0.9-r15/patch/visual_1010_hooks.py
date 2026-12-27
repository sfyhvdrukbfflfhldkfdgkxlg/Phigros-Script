"""Route the real visual session through the high refresh rate tracker."""
from pathlib import Path


def apply(decoded: Path):
    path, = decoded.glob("smali*/io/github/phiscript/capture/SessionEngine.smali")
    text = path.read_text(encoding="utf-8")
    old = "Lio/github/phiscript/vision/VisualNoteTracker;"
    new = "Lio/github/phiscript/vision/AdaptiveVisualTracker;"
    constructor = "invoke-direct/range {v5 .. v11}, " + old + "-><init>(JJILkotlin/jvm/internal/DefaultConstructorMarker;)V"
    for needle in ("new-instance v0, " + old, constructor, old + "->observe(", old + "->reset()V"):
        if text.count(needle) != 1:
            raise ValueError("Unexpected visual session call site: " + needle)
    text = text.replace(constructor, "invoke-direct {v5}, " + new + "-><init>()V").replace(old, new)
    path.write_text(text, encoding="utf-8")

    path, = decoded.glob("smali*/io/github/phiscript/capture/PhiraSessionEngine.smali")
    text = path.read_text(encoding="utf-8")
    shared = "Lio/github/phiscript/input/SharedChartPlayback;"
    service = "Lio/github/phiscript/input/TouchService;"
    call = "invoke-virtual/range {v0 .. v6}, " + service + "->play("
    if text.count(call) != 1:
        raise ValueError("Unexpected chart playback call site")
    text = text.replace(call, "invoke-static/range {v0 .. v6}, " + shared + "->playObserved(" + service)
    start = text.index(".method private final play(")
    end = text.index(".end method", start)
    play = text[start:end]
    frame = "Lio/github/phiscript/capture/CapturedFrame;"
    cast = "check-cast v0, " + frame
    if play.count(cast) != 1 or "move-object/from16 v1, p0" not in play:
        raise ValueError("Unexpected chart watchdog registers")
    observe = "invoke-static {v1, v0}, " + shared + "->observe(Ljava/lang/Object;" + frame + ")V"
    text = text[:start] + play.replace(cast, cast + "\n\n    " + observe) + text[end:]
    path.write_text(text, encoding="utf-8")
