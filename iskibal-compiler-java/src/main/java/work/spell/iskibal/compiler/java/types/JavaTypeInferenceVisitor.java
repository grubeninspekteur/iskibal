package work.spell.iskibal.compiler.java.types;

import module java.base;

import module iskibal.rule.model;
import work.spell.iskibal.compiler.java.types.JavaType.ClassType;
import work.spell.iskibal.compiler.java.types.JavaType.UnknownType;
import work.spell.iskibal.model.Expression.Assignment;
import work.spell.iskibal.model.Expression.Binary;
import work.spell.iskibal.model.Expression.Block;
import work.spell.iskibal.model.Expression.Identifier;
import work.spell.iskibal.model.Expression.Literal;
import work.spell.iskibal.model.Expression.MessageSend;
import work.spell.iskibal.model.Expression.Navigation;

/// Walks the AST and infers Java types for expressions.
///
/// This visitor produces [JavaTypedExpression] instances that pair each
/// expression with its resolved type. The type information is then used during
/// code generation to produce type-correct Java code.
public final class JavaTypeInferenceVisitor {

    private final JavaTypeInferenceContext context;
    private final Map<Expression, JavaTypedExpression> typeCache;

    /// Creates a visitor with the given context.
    public JavaTypeInferenceVisitor(JavaTypeInferenceContext context) {
        this(context, new HashMap<>());
    }

    /// Creates a visitor with the given context and shared cache.
    private JavaTypeInferenceVisitor(JavaTypeInferenceContext context,
            Map<Expression, JavaTypedExpression> sharedCache) {
        this.context = context;
        this.typeCache = sharedCache;
    }

    /// Infers the type of an expression.
    public JavaTypedExpression infer(Expression expr) {
        // Check cache first
        JavaTypedExpression cached = typeCache.get(expr);
        if (cached != null) {
            return cached;
        }

        JavaTypedExpression result = switch (expr) {
            case Identifier id -> inferIdentifier(id);
            case Literal lit -> inferLiteral(lit);
            case MessageSend ms -> inferMessageSend(ms);
            case Binary bin -> inferBinary(bin);
            case Assignment assign -> inferAssignment(assign);
            case Navigation nav -> inferNavigation(nav);
            case Block block -> inferBlock(block);
        };

        typeCache.put(expr, result);
        return result;
    }

    private JavaTypedExpression inferIdentifier(Identifier id) {
        String name = id.name();

        // Handle @ prefix for globals
        if (name.startsWith("@")) {
            String globalName = name.substring(1);
            JavaType type = context.lookupGlobal(globalName);
            return new JavaTypedExpression(id, type);
        }

        JavaType type = context.lookupIdentifier(name);
        return new JavaTypedExpression(id, type);
    }

    private JavaTypedExpression inferLiteral(Literal lit) {
        JavaType type = switch (lit) {
            case Literal.StringLiteral _ -> JavaType.STRING;
            case Literal.NumberLiteral _ -> JavaType.BIG_DECIMAL;
            case Literal.BooleanLiteral _ -> JavaType.PrimitiveType.BOOLEAN;
            case Literal.NullLiteral _ -> JavaType.OBJECT;
            case Literal.ListLiteral ll -> inferListLiteralType(ll);
            case Literal.SetLiteral sl -> inferSetLiteralType(sl);
            case Literal.MapLiteral ml -> inferMapLiteralType(ml);
        };
        return new JavaTypedExpression(lit, type);
    }

    private JavaType inferListLiteralType(Literal.ListLiteral lit) {
        if (lit.elements().isEmpty()) {
            return ClassType.collection("java.util.List", JavaType.OBJECT);
        }
        // Infer element type from first element
        JavaType elementType = infer(lit.elements().getFirst()).type();
        return ClassType.collection("java.util.List", elementType);
    }

    private JavaType inferSetLiteralType(Literal.SetLiteral lit) {
        if (lit.elements().isEmpty()) {
            return ClassType.collection("java.util.Set", JavaType.OBJECT);
        }
        // Infer element type from first element
        JavaType elementType = infer(lit.elements().iterator().next()).type();
        return ClassType.collection("java.util.Set", elementType);
    }

    private JavaType inferMapLiteralType(Literal.MapLiteral lit) {
        if (lit.entries().isEmpty()) {
            return ClassType.map("java.util.Map", JavaType.OBJECT, JavaType.OBJECT);
        }
        // Infer key/value types from first entry
        var firstEntry = lit.entries().entrySet().iterator().next();
        JavaType keyType = infer(firstEntry.getKey()).type();
        JavaType valueType = infer(firstEntry.getValue()).type();
        return ClassType.map("java.util.Map", keyType, valueType);
    }

    private JavaTypedExpression inferMessageSend(MessageSend ms) {
        JavaType referencedType = referencedType(ms.receiver());
        if (referencedType != null) {
            JavaType resultType = resolveExecutable(ms).map(ResolvedExecutable::returnType)
                    .orElseGet(() -> isConstructorCall(ms)
                            ? referencedType
                            : UnknownType.withHint(referencedType.qualifiedName() + " static message"));
            return new JavaTypedExpression(ms, resultType);
        }

        JavaTypedExpression receiver = infer(ms.receiver());

        JavaType resultType = switch (ms) {
            case MessageSend.UnaryMessage um -> inferUnaryMessageType(receiver, um);
            case MessageSend.KeywordMessage km -> inferKeywordMessageType(receiver, km);
            case MessageSend.DefaultMessage _ -> JavaType.OBJECT; // apply() returns Object
        };

        return new JavaTypedExpression(ms, resultType);
    }

    /// Returns the type an expression refers to if it is an imported type alias
    /// (used as receiver of static messages), or `null` otherwise.
    ///
    /// @param expr
    ///            the expression
    /// @return the referenced type, or `null`
    public JavaType referencedType(Expression expr) {
        return expr instanceof Identifier id ? context.lookupTypeAlias(id.name()) : null;
    }

    /// Returns true if the message send constructs an object: `Type new` or
    /// `Type new: arg1 label: arg2`.
    ///
    /// @param ms
    ///            the message send
    /// @return whether this is a constructor call
    public boolean isConstructorCall(MessageSend ms) {
        if (referencedType(ms.receiver()) == null) {
            return false;
        }
        return switch (ms) {
            case MessageSend.UnaryMessage um -> "new".equals(um.selector());
            case MessageSend.KeywordMessage km -> "new".equals(km.parts().getFirst().keyword());
            case MessageSend.DefaultMessage _ -> false;
        };
    }

    /// Resolves the Java method or constructor invoked by a message send, using
    /// reflection on the receiver type.
    ///
    /// Multi-keyword messages map to the concatenated selector (`find:cardsOfType:`
    /// → `findCardsOfType`); if no such method exists, a method named after the
    /// first keyword with the same number of arguments is used (`of:month:day:` →
    /// `of`), which allows calling Java APIs with positional parameters.
    ///
    /// @param ms
    ///            the message send
    /// @return the resolved executable, or empty if the receiver type is unknown
    ///         or no matching method exists
    public Optional<ResolvedExecutable> resolveExecutable(MessageSend ms) {
        List<Expression> arguments = switch (ms) {
            case MessageSend.KeywordMessage km ->
                km.parts().stream().map(MessageSend.KeywordMessage.KeywordPart::argument).toList();
            case MessageSend.UnaryMessage _,MessageSend.DefaultMessage _ -> List.of();
        };
        if (ms instanceof MessageSend.DefaultMessage) {
            return Optional.empty();
        }
        List<JavaType> argumentTypes = arguments.stream().map(arg -> infer(arg).type()).toList();

        JavaType referencedType = referencedType(ms.receiver());
        if (referencedType != null) {
            if (isConstructorCall(ms)) {
                return context.resolver().resolveConstructor(referencedType, argumentTypes);
            }
            return context.resolver().resolveMethod(referencedType, candidateMethodNames(ms), argumentTypes, true);
        }

        JavaType receiverType = infer(ms.receiver()).type();
        if (receiverType instanceof UnknownType) {
            return Optional.empty();
        }
        return context.resolver().resolveMethod(receiverType, candidateMethodNames(ms), argumentTypes, false);
    }

    private static List<String> candidateMethodNames(MessageSend ms) {
        return switch (ms) {
            case MessageSend.UnaryMessage um -> List.of(um.selector());
            case MessageSend.KeywordMessage km -> {
                String first = km.parts().getFirst().keyword();
                if (km.parts().size() == 1) {
                    yield List.of(first);
                }
                StringBuilder concatenated = new StringBuilder(first);
                for (int i = 1; i < km.parts().size(); i++) {
                    concatenated.append(capitalize(km.parts().get(i).keyword()));
                }
                yield List.of(concatenated.toString(), first);
            }
            case MessageSend.DefaultMessage _ -> List.of();
        };
    }

    private JavaType inferUnaryMessageType(JavaTypedExpression receiver, MessageSend.UnaryMessage um) {
        return switch (um.selector()) {
            // Boolean-returning collection operations
            case "exists", "notEmpty", "doesNotExist", "empty", "isEmpty" -> JavaType.PrimitiveType.BOOLEAN;

            // Numeric aggregation
            case "sum" -> JavaType.BIG_DECIMAL;

            // Size/count operations
            case "size", "count" -> JavaType.PrimitiveType.INT;

            // Default: try to resolve as a method call on the receiver type
            default -> resolveMethodReturnType(receiver.type(), um);
        };
    }

    private JavaType inferKeywordMessageType(JavaTypedExpression receiver, MessageSend.KeywordMessage km) {
        if (km.parts().size() == 1) {
            String keyword = km.parts().getFirst().keyword();
            Expression arg = km.parts().getFirst().argument();

            return switch (keyword) {
                // Boolean-returning operations
                case "all", "contains", "and", "or" -> JavaType.PrimitiveType.BOOLEAN;

                // Collection filtering - returns same collection type
                case "where" -> receiver.type();

                // Index/key access - returns element type
                case "at" -> {
                    if (receiver.type().isCollection()) {
                        yield receiver.type().elementType();
                    }
                    if (receiver.type().isMap()) {
                        yield ((ClassType) receiver.type()).valueType();
                    }
                    yield JavaType.OBJECT;
                }

                // each returns void (side effect)
                case "each" -> JavaType.PrimitiveType.VOID;

                // Default: try to resolve as a method call
                default -> resolveMethodReturnType(receiver.type(), km);
            };
        }

        // Multi-keyword message - resolve as method call
        return resolveMethodReturnType(receiver.type(), km);
    }

    private JavaType resolveMethodReturnType(JavaType receiverType, MessageSend ms) {
        return resolveExecutable(ms).map(ResolvedExecutable::returnType)
                .orElseGet(() -> UnknownType.withHint(receiverType.qualifiedName() + " message"));
    }

    private JavaTypedExpression inferBinary(Binary bin) {
        JavaTypedExpression left = infer(bin.left());
        JavaTypedExpression right = infer(bin.right());

        JavaType resultType = switch (bin.operator()) {
            // Comparison operators return boolean
            case EQUALS, NOT_EQUALS, GREATER_THAN, GREATER_EQUALS, LESS_THAN, LESS_EQUALS ->
                JavaType.PrimitiveType.BOOLEAN;

            // Arithmetic operators return BigDecimal (Iskara uses BigDecimal for all
            // numbers)
            case PLUS, MINUS, MULTIPLY, DIVIDE -> JavaType.BIG_DECIMAL;
        };

        return new JavaTypedExpression(bin, resultType);
    }

    private JavaTypedExpression inferAssignment(Assignment assign) {
        JavaTypedExpression value = infer(assign.value());
        // Assignment expression has the type of the assigned value
        return new JavaTypedExpression(assign, value.type());
    }

    private JavaTypedExpression inferNavigation(Navigation nav) {
        List<String> names = nav.names();
        JavaType currentType;
        JavaType referencedType = referencedType(nav.receiver());
        if (referencedType != null) {
            // Type.CONSTANT: static field, then regular navigation
            currentType = context.resolver().resolveStaticField(referencedType, names.getFirst());
            names = names.subList(1, names.size());
        } else {
            currentType = infer(nav.receiver()).type();
        }
        boolean isCollectionNavigation = false;

        for (String name : names) {
            if (currentType.isCollection()) {
                // Navigation on collection - resolve property on element type
                // This will produce a collection of the property type (flatMap pattern)
                JavaType elementType = currentType.elementType();
                JavaType propertyType = context.resolver().resolveProperty(elementType, name);

                // Result is a collection of the property type
                if (currentType instanceof ClassType ct) {
                    currentType = ClassType.collection(ct.qualifiedName(), propertyType);
                } else {
                    currentType = ClassType.collection("java.util.List", propertyType);
                }
                isCollectionNavigation = true;
            } else {
                // Regular navigation
                currentType = context.resolver().resolveProperty(currentType, name);
            }
        }

        return new JavaTypedExpression(nav, currentType);
    }

    private JavaTypedExpression inferBlock(Block block) {
        // Create a child scope for the block, but share the type cache
        // so that expressions inside the block can be looked up later during code
        // generation
        JavaTypeInferenceContext blockContext = context.childScope();
        JavaTypeInferenceVisitor blockVisitor = new JavaTypeInferenceVisitor(blockContext, this.typeCache);

        JavaType lastType = JavaType.PrimitiveType.VOID;

        for (Statement stmt : block.statements()) {
            if (stmt instanceof Statement.LetStatement ls) {
                // Declare the variable with its inferred type
                JavaTypedExpression valueTyped = blockVisitor.infer(ls.expression());
                blockContext.declareLocal(ls.name(), valueTyped.type());
                lastType = valueTyped.type();
            } else if (stmt instanceof Statement.ExpressionStatement es) {
                JavaTypedExpression exprTyped = blockVisitor.infer(es.expression());
                lastType = exprTyped.type();
            }
        }

        // Block's type is the type of its last expression
        return new JavaTypedExpression(block, lastType);
    }

    /// Returns the cached type for an expression, if available.
    public JavaType getType(Expression expr) {
        JavaTypedExpression typed = typeCache.get(expr);
        return typed != null ? typed.type() : UnknownType.INSTANCE;
    }

    /// Returns the inference context.
    public JavaTypeInferenceContext context() {
        return context;
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) {
            return s;
        }
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
