# Smart BMS – E-bike & Scooter

Android app foundation for Bluetooth Low Energy (BLE) BMS discovery and monitoring for electric bicycle and scooter battery packs.

## Current scope
- Scan and list nearby BLE devices.
- Connect to a selected device and discover GATT services and characteristics.
- Read characteristics and subscribe to notifications where supported.
- Hebrew RTL interface.

## Important compatibility note
There is no universal BMS protocol. This app provides generic BLE discovery/inspection; meaningful battery values and safe control require a verified protocol adapter for each BMS family/firmware (for example JK, JBD/Xiaoxiang, Daly, ANT). It deliberately does not send arbitrary write commands to a battery controller.

## Build
GitHub Actions builds a debug APK on every push. Download it from Actions → latest workflow run → Artifacts.
