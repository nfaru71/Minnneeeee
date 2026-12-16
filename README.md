# AlleyVerse Android prototype

A minimal Android/OpenGL ES 2.0 starter with a basic LAN TCP host/join connection on port 8888.

## Build
GitHub Actions runs on pushes to `main` and can also be started manually from the Actions tab. The debug APK is uploaded as the `AlleyVerse-debug-apk` artifact.

## Current prototype limits
This is an early compile/build scaffold, not the finished multiplayer game. It currently provides a simple OpenGL scene and TCP socket connection test. It does not yet include player replication, textured voxel geometry, joystick/camera controls, chat bubbles, projectile effects, or production-ready LAN discovery.
