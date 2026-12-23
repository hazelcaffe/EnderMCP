package io.github.hazelcaffe.endermcp.path;

/** The world as the pathfinder sees it. Tests use a small made-up one. */
public interface PathWorld {
    Cell cell(int x, int y, int z);
}
