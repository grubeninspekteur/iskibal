package work.spell.iskibal.compiler.java.api;

import module java.base;

import org.jspecify.annotations.Nullable;

/// Options for Java code generation.
///
/// @param packageName
///            the package name for generated classes
/// @param className
///            the name of the generated class
/// @param generateNullChecks
///            whether to generate null safety checks for navigation expressions
/// @param typeClassLoader
///            the class loader to use for resolving types, or `null` to disable
///            type inference
/// @param diagnosticsEnabled
///            whether to generate a `RuleListener` field and inject listener
///            call sites so rule firing can be observed at runtime
/// @param mathContext
///            precision and rounding mode applied to numeric division and
///            multiplication in generated code. Defaults to
///            [MathContext#DECIMAL128] (34 significant digits, `HALF_EVEN`), so
///            that divisions like `1 / 3` yield a rounded result instead of
///            failing. Use [MathContext#UNLIMITED] to require exact results.
public record JavaCompilerOptions(String packageName, String className, boolean generateNullChecks,
        @Nullable ClassLoader typeClassLoader, boolean diagnosticsEnabled, MathContext mathContext) {

    /// The math context used when none is specified.
    public static final MathContext DEFAULT_MATH_CONTEXT = MathContext.DECIMAL128;

    /// Canonical constructor validating the math context.
    public JavaCompilerOptions {
        Objects.requireNonNull(mathContext, "mathContext");
    }

    /// Creates default options with no package and "GeneratedRules" class name.
    public static JavaCompilerOptions defaults() {
        return new JavaCompilerOptions("", "GeneratedRules", true, null, false, DEFAULT_MATH_CONTEXT);
    }

    /// Creates options with the specified package and class name, with null checks
    /// enabled.
    public static JavaCompilerOptions of(String packageName, String className) {
        return new JavaCompilerOptions(packageName, className, true, null, false, DEFAULT_MATH_CONTEXT);
    }

    /// Creates options with the specified package, class name, and null check
    /// setting.
    public static JavaCompilerOptions of(String packageName, String className, boolean generateNullChecks) {
        return new JavaCompilerOptions(packageName, className, generateNullChecks, null, false, DEFAULT_MATH_CONTEXT);
    }

    /// Creates options with type inference enabled using the specified class loader.
    public static JavaCompilerOptions withTypeInference(String packageName, String className,
            ClassLoader typeClassLoader) {
        return new JavaCompilerOptions(packageName, className, true, typeClassLoader, false, DEFAULT_MATH_CONTEXT);
    }

    /// Creates options with diagnostics (rule listener) enabled.
    public static JavaCompilerOptions withDiagnostics(String packageName, String className) {
        return new JavaCompilerOptions(packageName, className, true, null, true, DEFAULT_MATH_CONTEXT);
    }

    /// Returns a copy of these options using the given math context for numeric
    /// division and multiplication.
    public JavaCompilerOptions withMathContext(MathContext mathContext) {
        return new JavaCompilerOptions(packageName, className, generateNullChecks, typeClassLoader, diagnosticsEnabled,
                mathContext);
    }

    /// Returns true if type inference is enabled.
    public boolean typeInferenceEnabled() {
        return typeClassLoader != null;
    }

    /// Returns the fully qualified class name.
    public String fullyQualifiedClassName() {
        if (packageName == null || packageName.isEmpty()) {
            return className;
        }
        return packageName + "." + className;
    }

    /// Returns the file path for the generated class.
    public String filePath() {
        String path = className + ".java";
        if (packageName != null && !packageName.isEmpty()) {
            path = packageName.replace('.', '/') + "/" + path;
        }
        return path;
    }
}
