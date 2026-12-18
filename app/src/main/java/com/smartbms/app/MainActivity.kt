package com.smartbms.app

import android.Manifest
import android.app.Activity
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var list: LinearLayout
    private var gatt: BluetoothGatt? = null
    private val devices = linkedMapOf<String, BluetoothDevice>()
    private val btAdapter: BluetoothAdapter? get() = (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    private val scanner get() = btAdapter?.bluetoothLeScanner

    private fun permissionsOk(): Boolean {
        val needed = if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT) else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        val missing = needed.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) { requestPermissions(missing.toTypedArray(), 10); return false }
        return true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(18, 28, 18, 16) }
        root.addView(TextView(this).apply { text = "Smart BMS"; textSize = 26f; gravity = Gravity.CENTER; setPadding(0,0,0,12) })
        status = TextView(this).apply { text = "מוכן לסריקת בקרי סוללה"; textSize = 16f; setPadding(0,8,0,16) }
        root.addView(status)
        root.addView(Button(this).apply { text = "סרוק בקרי BMS בסביבה"; setOnClickListener { startScan() } })
        root.addView(Button(this).apply { text = "התנתק"; setOnClickListener { gatt?.disconnect(); gatt?.close(); gatt = null; status.text = "נותק" } })
        val scroll = ScrollView(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0,12,0,0) }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        if (btAdapter == null) status.text = "המכשיר אינו תומך ב-Bluetooth"
    }

    private fun startScan() {
        if (!permissionsOk()) return
        if (btAdapter?.isEnabled != true) { status.text = "יש להפעיל Bluetooth בטלפון"; return }
        devices.clear(); list.removeAllViews(); status.text = "סורק למשך 15 שניות…"
        try { scanner?.startScan(scanCallback) } catch (_: SecurityException) { status.text = "אין הרשאת Bluetooth" }
        list.postDelayed({ try { scanner?.stopScan(scanCallback) } catch (_: Exception) {}; status.text = "הסריקה הסתיימה. התקנים שנמצאו: " + devices.size }, 15000)
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device
            val address = try { device.address } catch (_: SecurityException) { return }
            if (devices.containsKey(address)) return
            devices[address] = device
            val name = try { device.name ?: result.scanRecord?.deviceName ?: "התקן ללא שם" } catch (_: SecurityException) { "התקן Bluetooth" }
            runOnUiThread {
                list.addView(Button(this@MainActivity).apply {
                    text = name + "\n" + address + " • RSSI " + result.rssi + " dBm"
                    setOnClickListener { connect(device, name) }
                })
            }
        }
        override fun onScanFailed(errorCode: Int) { runOnUiThread { status.text = "הסריקה נכשלה: " + errorCode } }
    }

    private fun connect(device: BluetoothDevice, name: String) {
        if (!permissionsOk()) return
        try {
            status.text = "מתחבר אל " + name + "…"
            gatt?.close()
            gatt = device.connectGatt(this, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        } catch (_: SecurityException) { status.text = "אין הרשאת Bluetooth" }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, statusCode: Int, newState: Int) {
            runOnUiThread {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    status.text = "מחובר. קורא שירותים…"
                    try { g.discoverServices() } catch (_: SecurityException) { status.text = "אין הרשאת Bluetooth" }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) status.text = "החיבור נותק. קוד: " + statusCode
            }
        }
        override fun onServicesDiscovered(g: BluetoothGatt, statusCode: Int) {
            runOnUiThread {
                list.removeAllViews()
                if (statusCode != BluetoothGatt.GATT_SUCCESS) { status.text = "קריאת השירותים נכשלה: " + statusCode; return@runOnUiThread }
                status.text = "מחובר. שירותי GATT שנמצאו: " + g.services.size + ". נדרשת התאמת פרוטוקול להצגת נתוני סוללה."
                g.services.forEach { service ->
                    list.addView(TextView(this@MainActivity).apply { text = "שירות: " + service.uuid; textSize = 15f; setPadding(0,12,0,4) })
                    service.characteristics.forEach { ch ->
                        val props = mutableListOf<String>()
                        if (ch.properties and BluetoothGattCharacteristic.PROPERTY_READ != 0) props.add("קריאה")
                        if (ch.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) props.add("התראות")
                        if (ch.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) props.add("כתיבה")
                        list.addView(TextView(this@MainActivity).apply { text = "  • " + ch.uuid + " [" + props.joinToString(", ") + "]"; textSize = 12f; setPadding(8,3,0,3) })
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try { scanner?.stopScan(scanCallback); gatt?.close() } catch (_: Exception) {}
    }
}
