package pro.mikey.xray.core;

/// Everything the scanner threads need to know about a scan. Replaced as a whole when any of it changes, so a scan can
/// tell it's out of date by comparing the instance.
///
/// @param originX chunk that outlines are positioned relative to, which keeps the coordinates small enough for floats
record ScanSession(BlockColorTable table, int originX, int originZ) {
}
