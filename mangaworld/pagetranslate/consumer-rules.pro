# ONNX Runtime's JNI code looks up ai.onnxruntime classes, fields and methods by name, so R8 in
# the consuming app must not strip or rename them.
-keep class ai.onnxruntime.** { *; }
