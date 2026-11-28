package cz.vsb.fei.bluetoothdevicelocator.viewmodel

import android.util.Log
import androidx.lifecycle.viewModelScope
import cz.vsb.fei.bluetoothdevicelocator.data.DeviceData
import cz.vsb.fei.bluetoothdevicelocator.data.DeviceEntity
import cz.vsb.fei.bluetoothdevicelocator.data.LocationData
import cz.vsb.fei.bluetoothdevicelocator.data.LocationEntity
import cz.vsb.fei.bluetoothdevicelocator.data.LocatorRepository
import cz.vsb.fei.bluetoothdevicelocator.hardware.BluetoothGateway
import cz.vsb.fei.bluetoothdevicelocator.hardware.BluetoothScanState
import cz.vsb.fei.bluetoothdevicelocator.hardware.CompassGateway
import cz.vsb.fei.bluetoothdevicelocator.hardware.LocationGateway
import cz.vsb.fei.bluetoothdevicelocator.ui.IScreen
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 *  Provides implementation of Bluetooth device locator ViewModel.
 */
class LocatorViewModelImpl(
    private val repository: LocatorRepository,
    private val bluetoothGateway: BluetoothGateway,
    private val locationGateway: LocationGateway,
    private val compassGateway: CompassGateway
) : LocatorViewModel() {

    /**
     * Backing field for currentScreen property.
     */
    private var _currentScreen = MutableStateFlow<IScreen>(IScreen.Menu)

    override val allDevices: StateFlow<Map<Long, DeviceEntity>> = repository.getAllDevices()
        .map { devices-> devices.associateBy { device -> device.deviceId } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyMap()
        )

    override val azimuthAngle: StateFlow<Float> = compassGateway.azimuth.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0f
    )

    override var cachedFindDeviceScreen : IScreen.FindDevice =
        IScreen.FindDevice(null, emptyList(), emptyMap())

    override val currentLocation: StateFlow<LocationData?> = locationGateway.currentLocation.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = null
    )

    override val currentScreen: StateFlow<IScreen> = _currentScreen.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = IScreen.Menu
    )

    override val devicesLastLocations: StateFlow<Map<DeviceEntity, LocationEntity?>> =
        repository.getDevicesLastLocation().stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyMap()
        )

    override val devicesLocations: StateFlow<Map<Long, List<LocationEntity>>> =
        repository.getDevicesLocations().map { locationsMap ->
            locationsMap.map { (device, locations) -> device.deviceId to locations}.toMap()
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyMap()
        )

    override val devicesLocationsSignalData : StateFlow<Map<Pair<Long, Long>, Float>> =
        repository.getDevicesLocationsSignalData().map {crossrefs ->
            crossrefs.associate { crossref ->
                Pair(
                    crossref.deviceId,
                    crossref.locationId
                ) to crossref.rssi
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyMap()
        )

    override val isBluetoothPerformingSingleScan: StateFlow<Boolean> = bluetoothGateway.scanState
        .map { state -> state == BluetoothScanState.SINGLE_SCAN }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    override val nearbyDevicesSingleScan: StateFlow<List<Pair<DeviceData, Double?>>> =
        combine(
            flow = bluetoothGateway.foundDevices,
            flow2 = bluetoothGateway.scanState,
            flow3 = locationGateway.currentLocation,
            flow4 = devicesLastLocations
        ) { devices, state, currentLocation, devicesLastLocations ->
            if (state == BluetoothScanState.CONTINUOUS_SCAN) {
                emptyList()
            } else {
                if (currentLocation != null) singleScanLocationCache = currentLocation
                val effectiveCurrentLocation = currentLocation ?: singleScanLocationCache

                val macAddressLocationShiftMap: Map<String, Double?> =
                    devicesLastLocations.map { (device, location) ->
                        device.macAddress to if (effectiveCurrentLocation != null) {
                            location?.calculateDistanceTo(
                                otherLatitude = effectiveCurrentLocation.latitude,
                                otherLongitude = effectiveCurrentLocation.longitude
                            )
                        } else {
                            null
                        }
                    }.toMap()

                devices.map { (macAddress, deviceData) ->
                    Pair(deviceData, macAddressLocationShiftMap[macAddress])
                }.sortedWith(this::nearbyDevicesComparator)
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    override val nearbyDevicesContinuousScan: StateFlow<Map<String, DeviceData>> =
        combine(
            flow = bluetoothGateway.foundDevices,
            flow2 = bluetoothGateway.scanState
        ) { devices, state ->
            if (state == BluetoothScanState.CONTINUOUS_SCAN) {
                devices
            } else {
                emptyMap()
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyMap()
        )

    /**
     * Caches the current location when Bluetooth single scan is active.
     */
    private var singleScanLocationCache: LocationData? = null

    override fun areLocationServicesEnabled(): Boolean =
        locationGateway.areLocationServicesEnabled()

    override fun changeCurrentScreen(screen: IScreen)  {
        val currentScreen = _currentScreen.value

        // stop hardware services when leaving specific pages
        if (currentScreen != screen) {
            if (currentScreen is IScreen.FindDevice) {
                compassGateway.stopCompassUpdates()
                locationGateway.stopLocationUpdates()
                stopBluetoothScan()
            } else if (currentScreen == IScreen.StoreNearbyDevices) {
                stopBluetoothScan()
                singleScanLocationCache = null
            }
        }

        _currentScreen.update { screen }
    }

    override fun getLocationsForDevice(deviceId: Long?): Flow<Map<Long, LocationEntity>> {
        return if (deviceId != null) repository.getDeviceLocations(deviceId)
            .map { locations-> locations.associateBy { location -> location.locationId } } else
            flowOf(emptyMap())
    }

    override fun isBluetoothEnabled(): Boolean {
        return bluetoothGateway.isBluetoothEnabled()
    }

    override fun navigateBack() {
        when (_currentScreen.value) {
            IScreen.StoreNearbyDevices, IScreen.ShowTrackedDevices ->
                changeCurrentScreen(IScreen.Menu)
            is IScreen.SingleDeviceLocations, is IScreen.FindDevice ->
                changeCurrentScreen(IScreen.ShowTrackedDevices)
            else -> {}
        }
    }

    override fun onCleared() {
        super.onCleared()

        // stop Bluetooth scanning, compass and location updates
        bluetoothGateway.stopScan()
        locationGateway.stopLocationUpdates()
        compassGateway.stopCompassUpdates()
    }

    override fun pauseFindDeviceSensors() {
        bluetoothGateway.stopScan()
        locationGateway.stopLocationUpdates()
        compassGateway.stopCompassUpdates()
    }

    override fun removeAllDevices() {
        viewModelScope.launch {
            repository.removeAllDevices()
        }
    }

    override fun removeDevice(deviceId: Long) {
        viewModelScope.launch {
            repository.removeDevice(deviceId)
        }
    }

    override fun removeDeviceLocation(deviceId: Long, locationId: Long) {
        viewModelScope.launch {
            repository.removeDeviceLocation(deviceId, locationId)
        }
    }

    override fun removeDeviceLocationsButLast(deviceId: Long) {
        viewModelScope.launch {
            repository.removeDeviceLocationsButLast(deviceId)
        }
    }

    override fun resumeFindDeviceSensors() {
        bluetoothGateway.startScan(
            isContinuous = true,
            alternativeSingleScanStopStrategy = null
        )
        locationGateway.startLocationUpdates()
        compassGateway.startCompassUpdates()
    }

    override fun saveDeviceWithLocation(
        deviceData: DeviceData,
        onSuccess: () -> Unit,
        onUnavailableLocation: () -> Unit
    ) {
        viewModelScope.launch {
            val deviceLocation: LocationData? = locationGateway.getCurrentLocation()
            if (deviceLocation != null) {
                Log.i("LocatorViewModel",
                    "Stored location: latitude: ${deviceLocation.latitude}, " +
                            "longitude: ${deviceLocation.longitude}, " +
                            "accuracy: ${deviceLocation.accuracy}")
                repository.insertDeviceWithLocation(
                    device = deviceData,
                    location = deviceLocation
                )
                onSuccess()
            } else {
                onUnavailableLocation()
            }
        }
    }

    override fun startBluetoothScan(isContinuous: Boolean) {
        if (!isContinuous) singleScanLocationCache = null
        bluetoothGateway.startScan(
            isContinuous = isContinuous,
            alternativeSingleScanStopStrategy = if (!isContinuous) this::stopBluetoothScan else null
        )
    }

    override fun startCompassUpdates() {
        compassGateway.startCompassUpdates()
    }

    override  fun startLocationUpdates() {
        locationGateway.startLocationUpdates()
    }

    override fun stopBluetoothScan() {
        locationGateway.stopLocationUpdates()
        bluetoothGateway.stopScan()
    }

    /**
     * Compares two devices based on their RSSI and name.
     * @param first First device to compare.
     * @param second Second device to compare.
     */
    private fun nearbyDevicesComparator(first: Pair<DeviceData, Double?>, second: Pair<DeviceData, Double?>): Int {
        return if ((first.second == null && second.second == null)
                    || (first.second != null && second.second != null)) {
            if (first.first.rssi != second.first.rssi) {
                second.first.rssi.compareTo(first.first.rssi)
            } else {
                first.first.name.compareTo(second.first.name)
            }
        } else if (first.second == null) {
            1;
        } else {
            -1;
        }
    }
}
