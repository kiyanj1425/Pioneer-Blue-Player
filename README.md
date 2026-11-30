# Pioneer Blue Player

A standalone Android car-audio player with a virtual Pioneer Carrozzeria-inspired faceplate.

## Current interface branch
The `carrozzeria-physical-interface` branch rebuilds the screen as a landscape virtual stereo:
- Brushed-silver faceplate and Carrozzeria badge
- Two interactive rotary controls
- Blue monochrome LCD-style display with low-resolution pixel animation
- Source, EQ, display-mode and USB controls
- Existing Android Bluetooth media-session bridge and USB audio picker retained

The built-in pixel animation is a temporary demo visual. The source promotional video still needs to be added and converted into the LCD pixel-video asset.

## Build
GitHub Actions builds a debug APK for `main` and `carrozzeria-physical-interface`.
