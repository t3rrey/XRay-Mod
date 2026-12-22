package pro.mikey.xray.core;

/// Everything the scanner threads need to know about a scan. Replaced as a whole when any of it changes, so a scan can
/// tell it's out of date by comparing the instance.
///
/// @param joined  whether touching blocks get one outline around them
/// @param quads   whether outlines are in the format of the game's own lines, for shader packs, instead of the faster one
/// @param originX chunk that outlines are positioned relative to, which keeps the coordinates small enough for floats
record ScanSession(BlockColorTable table, boolean joined, boolean quads, int originX, int originZ) {
}
