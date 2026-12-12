package io.github.phiscript.input;

import io.github.phiscript.engine.TouchEvent;
import java.util.List;

/** Compatibility with R15 ChordPlanner. The unified planner always uses a full chart. */
public final class NoiseWindows {
    private NoiseWindows(){}
    public static List<TouchEvent> current(){return null;}
}
