package work.spell.iskibal.compiler.java.types;

import module java.base;

/// A Java method or constructor selected for an Iskara message send.
///
/// @param name
///            the Java method name, or `<init>` for constructors
/// @param returnType
///            the return type (the declaring type for constructors)
/// @param parameterTypes
///            the declared parameter types, used to coerce arguments
public record ResolvedExecutable(String name, JavaType returnType, List<JavaType> parameterTypes) {

    /// Name used for constructors.
    public static final String CONSTRUCTOR = "<init>";

    public ResolvedExecutable {
        parameterTypes = List.copyOf(parameterTypes);
    }
}
