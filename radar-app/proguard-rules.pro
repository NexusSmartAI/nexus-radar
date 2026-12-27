# Classes named in the manifest are kept by the build tools.
# Unused code is removed, but names stay readable: a crash trace from the car must be useful without a mapping file.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable
