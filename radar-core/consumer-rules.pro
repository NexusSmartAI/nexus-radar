# ONNX Runtime: its native part looks up classes, fields and methods by name. The reporting classes are left out on purpose.
-keep class !ai.onnxruntime.telemetry.**,!ai.onnxruntime.TelemetryInitializer,ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.telemetry.**
