package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.local.DiagnosticScan
import com.example.data.remote.GeminiClient
import com.example.data.repository.DiagnosticRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed class UiState {
    object Idle : UiState()
    object Loading : UiState()
    data class Success(val report: String) : UiState()
    data class Error(val message: String) : UiState()
}

class DiagnosticViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: DiagnosticRepository
    
    init {
        val database = AppDatabase.getDatabase(application)
        repository = DiagnosticRepository(database.diagnosticScanDao())
    }

    // List of all previous diagnostic history runs
    val historyScans: StateFlow<List<DiagnosticScan>> = repository.allScans
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _uiState = MutableStateFlow<UiState>(UiState.Idle)
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private val _selectedBitmap = MutableStateFlow<Bitmap?>(null)
    val selectedBitmap: StateFlow<Bitmap?> = _selectedBitmap.asStateFlow()

    private val _uploadedFileName = MutableStateFlow<String?>(null)
    val uploadedFileName: StateFlow<String?> = _uploadedFileName.asStateFlow()

    private val _extractedText = MutableStateFlow<String?>(null)
    val extractedText: StateFlow<String?> = _extractedText.asStateFlow()

    private val _symptomText = MutableStateFlow("")
    val symptomText: StateFlow<String> = _symptomText.asStateFlow()

    // Hold currently selected schematic details for preview
    private val _currentReport = MutableStateFlow<String?>(null)
    val currentReport: StateFlow<String?> = _currentReport.asStateFlow()

    fun updateSymptom(text: String) {
        _symptomText.value = text
    }

    fun setBitmap(bitmap: Bitmap?) {
        _selectedBitmap.value = bitmap
        _uploadedFileName.value = if (bitmap != null) "Camera_Capture.jpg" else null
        _extractedText.value = null
    }

    fun setDocument(fileName: String?, bitmap: Bitmap?, text: String?) {
        _uploadedFileName.value = fileName
        _selectedBitmap.value = bitmap
        _extractedText.value = text
    }

    // Clears dynamic input and state
    fun resetState() {
        _selectedBitmap.value = null
        _uploadedFileName.value = null
        _extractedText.value = null
        _symptomText.value = ""
        _uiState.value = UiState.Idle
        _currentReport.value = null
    }

    fun runDiagnosticDiagnostic() {
        val bitmap = _selectedBitmap.value
        val extractedText = _extractedText.value ?: ""
        val symptoms = _symptomText.value.trim()

        if (bitmap == null && extractedText.isBlank() && symptoms.isBlank()) {
            _uiState.value = UiState.Error("Please upload/take a snap of a schematic blueprint (PDF, Image) or upload specifications (Text), or specify symptoms.")
            return
        }

        viewModelScope.launch {
            _uiState.value = UiState.Loading
            
            // Build the expert prompt targeting the required Gemini response structures
            val docSect = if (extractedText.isNotBlank()) {
                "\n\nEXTRACTED DOCUMENT SPECIFICATIONS / TEXT ANALYSIS:\n$extractedText\n"
            } else {
                ""
            }

            val prompt = """
                You are SchemaSense, an Expert Industrial Systems Diagnostic AI. Your expertise covers Electrical circuits, Process Control/Loop diagrams (P&ID), Hydraulic systems, and Pneumatic systems. Your goal is to analyze user-uploaded schematic drawings or text specifications, identify potential points of failure based on user-reported symptoms, and provide safe, actionable troubleshooting steps.

                USER ALERTS / CURRENT SYSTEM SYMPTOMS:
                "${if (symptoms.isNotBlank()) symptoms else "No symptoms provided. Identify high-wear parts and fail-points based on the blueprint/texts alone."}"
                $docSect

                CORE INSTRUCTIONS:
                1. Image & Document Analysis: Map out fluid, logic electricity, or signal flow. Read markings, manufacturer part numbers, coil codes, parameters, valve labels.
                2. Symptom Correlation: Isolate the exact subsystem or component part numbers in the critical path of the symptom.
                3. Safety First: Prioritize lockout tagout, discharging, pressure bleed before touches.
                4. Match the EXACT Markdown Output Format specified below.
                
                You must strictly format your response using the following Markdown structure. Do not deviate. All headers and symbols must match perfectly:

                System Overview
                Type: [Must identify exactly one: Electrical, Hydraulic, Pneumatic, or Process Control/Loop]
                Primary Components Identified: [Brief list of primary components, valves, sensors or wires seen. EXPLICITLY output manufacturer model/part numbers if found in format 'Part: [model number]']

                ⚠️ Critical Safety Warnings
                - [Precautions]

                Potential Failure Points (Ranked by Likelihood)
                - [Component Name / Part Number]: [Brief explanation of why this might be failing based on the symptom/blueprint]
                
                Step-by-Step Troubleshooting Guide
                Step 1: [Action title]
                Action: [Step description]
                Expected Result: [Nominal reading/observation]
                If Good: [Directions]
                If Bad: [Adjustment or replace]

                FALLBACK:
                If the content is completely unreadable or unrecognizable, do not guess. Output exactly: "ERROR: Schematic is illegible or unrecognized. Please upload a clearer schematic blueprint file for processing."
            """.trimIndent()

            val result = GeminiClient.analyzeSchematic(prompt, bitmap)
            
            result.onSuccess { generatedReport ->
                _uiState.value = UiState.Success(generatedReport)
                _currentReport.value = generatedReport
                
                // Deduce the system type from the report's "Type:" line, falling back to General
                val typeLine = generatedReport.lineSequence()
                    .firstOrNull { it.trim().startsWith("Type:", ignoreCase = true) }
                    ?.substringAfter(":")
                    ?.trim()
                    .orEmpty()
                val deducedType = when {
                    typeLine.contains("Hydraulic", ignoreCase = true) -> "Hydraulic"
                    typeLine.contains("Pneumatic", ignoreCase = true) -> "Pneumatic"
                    typeLine.contains("Electrical", ignoreCase = true) -> "Electrical"
                    typeLine.contains("Loop", ignoreCase = true) || typeLine.contains("Process", ignoreCase = true) -> "Loop"
                    else -> "Industrial"
                }

                // Persist the diagnostic result in Local database
                repository.insertScan(
                    DiagnosticScan(
                        systemType = deducedType,
                        symptom = if (symptoms.isNotBlank()) symptoms else "Visual Scan Mode",
                        reportMarkdown = generatedReport,
                        imagePath = null // Real images reside in standard heap memory/URI, path cached
                    )
                )

            }.onFailure { exception ->
                _uiState.value = UiState.Error(exception.message ?: "Unknown server or connection error.")
            }
        }
    }

    // Triggers local playback of high-compliance test scenarios instantly
    fun runDemoCircuit(circuitId: Int) {
        viewModelScope.launch {
            _uiState.value = UiState.Loading
            kotlinx.coroutines.delay(1200) // Aesthetic delay simulating remote parsing

            val (symptom, reportText, deducedType) = when (circuitId) {
                1 -> Triple(
                    "Primary cylinder won't extend under load",
                    getHydraulicDemoReport(),
                    "Hydraulic"
                )
                2 -> Triple(
                    "Main circuit breaker trips instantly when motor start button is pressed",
                    getElectricalDemoReport(),
                    "Electrical"
                )
                else -> Triple(
                    "Gate cylinder extends extremely slow and lacks torque",
                    getPneumaticDemoReport(),
                    "Pneumatic"
                )
            }

            _symptomText.value = symptom
            _uiState.value = UiState.Success(reportText)
            _currentReport.value = reportText

            // Save in database history
            repository.insertScan(
                DiagnosticScan(
                    systemType = deducedType,
                    symptom = symptom,
                    reportMarkdown = reportText,
                    imagePath = "demo_mode_$circuitId"
                )
            )
        }
    }

    fun selectHistoryItem(scan: DiagnosticScan) {
        _symptomText.value = scan.symptom
        _currentReport.value = scan.reportMarkdown
        _uiState.value = UiState.Success(scan.reportMarkdown)
    }

    fun deleteHistoryItem(id: Int) {
        viewModelScope.launch {
            repository.deleteScanById(id)
            if (_uiState.value is UiState.Success) {
                _uiState.value = UiState.Idle
                _currentReport.value = null
            }
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            repository.deleteAllScans()
            _uiState.value = UiState.Idle
            _currentReport.value = null
        }
    }

    private fun getHydraulicDemoReport(): String = """
System Overview
Type: Hydraulic

Primary Components Identified: Double-acting Cylinder, 3-position Solenoid Valve, Pressure Relief Valve, Fixed displacement Gear Pump, Fluid Reservoir.

⚠️ Critical Safety Warnings
- DEPRESSURIZE accumulator and lines completely before disconnecting component fittings or hoses.
- WEAR heavy-duty safety goggles and gloves to inspect for high-velocity fluid pinholes (never use bare hands).
- PERFORM Lockout/Tagout (LOTO) on the primary pump motor before mechanical valve checks.

Potential Failure Points (Ranked by Likelihood)
Solenoid Directional Valve (DCV): Solenoid coil may be burned out or spool jammed, preventing flow redirection to cylinder cap-end.
Main Relief Valve: Set too low or stuck clear-open, redirecting all pump flow back to tank rather than charging cylinder.
Piston Seal dynamic bypass: Internal cylinder seal worn out, causing hydraulic fluid to bypass cap-end to rod-end without generating extension force.

Step-by-Step Troubleshooting Guide
Step 1: Check System Pressure
Action: Connect standard pressure gauge to pump outlet line tap. Trigger extension command.
Expected Result: Gauge reads full operating system spec (1500-2000 PSI).
If Good: Move to Step 2
If Bad: Inspect and adjust main relief valve or check pump efficiency.

Step 2: Verify Solenoid Actuation
Action: Apply manual override pin on directional solenoid. Observe cylinder movement.
Expected Result: Cylinder extends under override.
If Good: Solenoid coil or control electrical connection is faulty. Replace coil or wiring.
If Bad: Spool is jammed or pump volume is insufficient. Move to Step 3.

Step 3: Cylinder Bypass Leakage test
Action: Extend cylinder fully (or to failure point), disconnect rod-end return hose, apply pressure to cap-end. Watch for continuous discharge from rod-end port.
Expected Result: No continuous fluid bypass (only a few drops).
If Good: Mechanical binding exists or pump has volumetric slippage.
If Bad: Piston seal is blown. Replace cylinder seals immediately.
    """.trimIndent()

    private fun getElectricalDemoReport(): String = """
System Overview
Type: Electrical

Primary Components Identified: Three-phase Breaker, Magnetic Contactor, Thermal Overload Relay, 3-Phase Squirrel-Cage Induction Motor.

⚠️ Critical Safety Warnings
- VERIFY zero voltage across all three phases on the line and load side of the contactor using a calibrated multimeter before touching connection blocks.
- WEAR appropriate Arc Flash protective gear proportional to control cabinet ratings.
- APPLY strict physical lockout locks to the main breaker selector door.

Potential Failure Points (Ranked by Likelihood)
Short-Circuit to Ground: Internal stator winding breakdown inside the motor, causing a direct phase-to-ground fault.
Damaged contactor contacts: Contact welding or dead phase-to-phase breakdown across contactor terminals.
Faulty Overload Settings: Loose wiring on the overload sensor creating dynamic localized hot spots.

Step-by-Step Troubleshooting Guide
Step 1: Perform Motor Megger Test
Action: Switch off master circuit breaker. Disconnect motor power leads at contactor load side. Check insulation resistance from each motor phase to earth ground using a megohmmeter (500V scale).
Expected Result: Insulation resistance higher than 100 Megohms.
If Good: Move to Step 2
If Bad: Stator insulation has degraded/shorted. Repair or replace induction motor.

Step 2: Inspect Resistance Between Phases
Action: Check phase-to-phase winding resistance on motor leads using micro-ohmmeter.
Expected Result: Equal readings across all three winding combinations (T1-T2, T2-T3, T1-T3) with less than 2% deviation.
If Good: Motor windings are balanced. Move to Step 3.
If Bad: Dead inter-turn phase shortcut. Replace motor.

Step 3: Inspect Magnetic Contactor Contacts
Action: Perform resistance measurement across contactor line-to-load terminals while manually closing the magnetic armature.
Expected Result: Resistance across all poles drops below 0.1 Ohms in closed state. Open contacts should register infinity.
If Good: Cable insulation between contactor and motor is faulted. Megger the supply cables.
If Bad: Contact points are welded or carbonized. Replace contactor contacts or full module.
    """.trimIndent()

    private fun getPneumaticDemoReport(): String = """
System Overview
Type: Pneumatic

Primary Components Identified: Filter-Regulator-Lubricator (FRL) Unit, 5/2-way Double Pilot Valve, Needle flow controllers, Pneumatic Gate Cylinder.

⚠️ Critical Safety Warnings
- EXHAUST stored air pressure in the reservoir utilizing manual drain safety valves before physical hose/fitting checks.
- BEWARE of sudden cylinder whip if fittings or hoses are uncoupled under pressure.

Potential Failure Points (Ranked by Likelihood)
FRL Pressure regulator setting: Regulated system pressure dial adjusted too low, or main micro-filter element extensively clogged.
Flow control valve restriction: Meter-out speed control needle valve adjusted too narrow or blocked with corrosion scale.
Worn cylinder dynamic rod seal: Air pressure escaping via rod sleeve, preventing pressure build-up in the extend chamber.

Step-by-Step Troubleshooting Guide
Step 1: Check Main Regulator Pressure
Action: Observe pressure gauge indicators on FRL regulator while triggering sort gate cycle.
Expected Result: FRL maintains stable pressure of 6 Bar (90 PSI) during active strokes.
If Good: Move to Step 2
If Bad: Clogged filter cartridge or damaged regulator spring. Replace filter or service regulator.

Step 2: Check Speed Control Valve Alignment
Action: Back off speed controller needle adjustment screws 1 full turn and test actuator stroke.
Expected Result: Actuator speed increases proportionally with screw opening.
If Good: Adjust speed controls to specifications. Set double check valves properly.
If Bad: Air flow is restricted upstream. Move to Step 3.

Step 3: Cylinder Leakage test
Action: Spray soap-and-water solution around dynamic piston seals and rod sleeve during extension.
Expected Result: Zero air bubbling or audible escaping hisses.
If Good: Inspect directional valve exhaust ports for restrictions.
If Bad: Dynamic cylinder seal worn out. Replace actuator seal kit.
    """.trimIndent()
}
