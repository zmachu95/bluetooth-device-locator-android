# Bluetooth Device Locator (Android)

A school project aimed at creating a practical Android application that allows users to scan for nearby Bluetooth devices and save their GPS locations. Stored locations can later be visualized on an interactive OpenStreetMap view and used to track down or navigate back to the devices using GPS distance, RSSI signal strength, and a built-in compass.

The application supports **English (`en-US`)** and **Czech (`cs-CZ`)** localizations.

## Download

You can download the latest installable `.apk` file from the [Releases](../../releases/latest) page.

## Key Features

* **Nearby Device Scanning:** Discovers active Classic Bluetooth and Bluetooth Low Energy (BLE) devices, displays signal strength (RSSI), and calculates the distance shift from a device's last known location if it is already tracked.
* **Location History Management:** Stores multiple timestamped locations per device, allowing users to inspect history, remove individual records, or keep only the most recent location.
* **Interactive Map & Navigation:** Visualizes single or multiple saved locations with GPS/RSSI accuracy circles, displays the user's live position, and automatically targets the nearest stored location.
* **Live Proximity & Compass Guidance:** Combines a smooth rotation-vector compass with a real-time RSSI proximity meter ("thermometer") for close-range tracking.

## Screenshots

### Main Menu & Device Scanning

| Main Menu | Scanning Nearby Devices | Scan Results & Location Shift |
| :---: | :---: | :---: |
| <img width="240" alt="Main Menu" src="https://github.com/user-attachments/assets/9d97fe38-5a27-4eed-8e3c-6735ed601413" /> | <img width="240" alt="Store Nearby Devices - Scanning" src="https://github.com/user-attachments/assets/19dc816d-6204-4692-b017-4ebd0b67f517" /> | <img width="240" alt="Store Nearby Devices - Results" src="https://github.com/user-attachments/assets/7a942a97-03ea-4fe2-ab8e-2bd2d6933fde" /> |

### Device & Location Management

| Tracked Devices Overview | Single Device Location History |
| :---: | :---: |
| <img width="260" alt="Overview of Tracked Devices" src="https://github.com/user-attachments/assets/ab152cf7-0695-4076-8d9d-0392f1eaa885" /> | <img width="260" alt="Overview of Locations for a Single Device" src="https://github.com/user-attachments/assets/02b66bd3-0e68-4ced-b7db-cc8d65eeb6db" /> |

### Map Navigation & Live Tracking

| Single Location Navigation | Multi-Location Tracking & Live Signal |
| :---: | :---: |
| <img width="260" alt="Navigating to a Single Device Location" src="https://github.com/user-attachments/assets/17a5d54f-0681-4b18-aea8-a5fdc0c14909" /> | <img width="260" alt="Tracking Multiple Locations with Active Signal" src="https://github.com/user-attachments/assets/02c578dc-2a49-4e8f-b673-84bdd744dff3" /> |

## Requirements & Permissions

### System Requirements
* **Minimum SDK:** Android 7.0 (API level 24) or higher
* **Hardware:** Physical Android device with Bluetooth, GPS/Location services, and Magnetometer/Accelerometer sensors (required for full sensor and scanning functionality)

### Required Permissions
The application requests the following runtime and manifest permissions depending on the Android version:

* **`BLUETOOTH_SCAN` & `BLUETOOTH_CONNECT` (Android 12+):** Required to discover nearby Bluetooth devices and read their names.
* **`BLUETOOTH` & `BLUETOOTH_ADMIN` (Android 11 and lower):** Legacy permissions for Bluetooth discovery.
* **`ACCESS_FINE_LOCATION` & `ACCESS_COARSE_LOCATION`:** Required for obtaining GPS coordinates when storing or tracking devices, as well as for Bluetooth scanning on older Android versions.
* **`INTERNET`:** Required by OSMDroid to download OpenStreetMap map tiles.

## Core Technologies & Architecture

* **Jetpack Compose & Material 3:** Modern declarative UI with lifecycle-aware sensor management.
* **Room Persistence Library:** Local SQLite database storing tracked devices, locations, and signal strength cross-references.
* **Android Bluetooth API (Classic & LE):** Dual scanning mechanism for discovering nearby active Bluetooth devices.
* **Fused Location Provider API:** High-accuracy GPS positioning with automatic reaction to system location service toggles.
* **OSMDroid (OpenStreetMap):** Map rendering with custom markers, accuracy radius overlays, and bounding-box camera framing.
* **Android Sensor API:** Uses `TYPE_ROTATION_VECTOR` (with `TYPE_GEOMAGNETIC_ROTATION_VECTOR` fallback) for real-time azimuth calculation.
