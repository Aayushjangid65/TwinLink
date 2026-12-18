package com.twinlink.app;

interface IShizukuHotspotService {
    void destroy() = 16777114;
    String executeHotspotCommand(boolean turnOn) = 1;
}
