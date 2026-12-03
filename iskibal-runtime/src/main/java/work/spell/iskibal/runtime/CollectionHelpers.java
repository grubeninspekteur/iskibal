package work.spell.iskibal.runtime;

import module java.base;

/// Runtime helper methods for collection operations in generated rule code.
public final class CollectionHelpers {

    private CollectionHelpers() {
        // Utility class
    }

    /// Accesses an element from a collection by index (for lists) or key (for maps).
    ///
    /// For lists, the index is converted to int. For maps, the key is used directly.
    ///
    /// @param collection
    ///            the collection to access (List or Map)
    /// @param indexOrKey
    ///            the index (for lists) or key (for maps)
    /// @return the element at the given index/key
    @SuppressWarnings("unchecked")
    public static <T> T at(Object collection, Object indexOrKey) {
        if (collection instanceof List<?> list) {
            int index = ((Number) indexOrKey).intValue();
            return (T) list.get(index);
        } else if (collection instanceof Map<?, ?> map) {
            return (T) map.get(indexOrKey);
        }
        throw new IllegalArgumentException("Cannot use 'at:' on " + collection.getClass().getName());
    }

    /// Creates a lazily evaluated set containing all integers in the range
    /// [start, end] inclusive.
    ///
    /// The range is not expanded eagerly; membership tests run in constant time.
    ///
    /// @param start
    ///            the start of the range (inclusive)
    /// @param end
    ///            the end of the range (inclusive)
    /// @return a set containing all integers from start to end
    /// @see NumericRange
    public static Set<BigDecimal> range(BigDecimal start, BigDecimal end) {
        return new NumericRange(start, end);
    }

    /// Creates a union view of multiple sets.
    ///
    /// Membership tests are delegated to the individual sets (see
    /// [#containsValue(Object, Object)]), so unions of large ranges such as
    /// `#{1..1000000, 2000000}` stay cheap. The elements are only materialized
    /// when the union is iterated.
    ///
    /// @param sets
    ///            the sets to union
    /// @return an unmodifiable set containing all elements from all input sets
    @SafeVarargs
    public static <T> Set<T> unionSets(Set<? extends T>... sets) {
        return new UnionSet<>(List.of(sets));
    }

    /// Checks whether a container holds an element, as used by the Iskara
    /// `contains:` message.
    ///
    /// - For maps, the keys are searched.
    /// - For collections, numbers are compared by their numeric value, so a list
    ///   of `BigDecimal` literals contains an `int` with the same value.
    /// - For strings, a substring search is performed.
    /// - A `null` container contains nothing.
    ///
    /// @param container
    ///            the map, collection or string to search
    /// @param element
    ///            the element to look for
    /// @return whether the element is contained
    /// @throws IllegalArgumentException
    ///             if the container is of an unsupported type
    public static boolean containsValue(Object container, Object element) {
        return switch (container) {
            case null -> false;
            case NumericRange range -> range.contains(element);
            case UnionSet<?> union -> union.contains(element);
            case Map<?, ?> map -> containsInCollection(map.keySet(), element);
            case Collection<?> collection -> containsInCollection(collection, element);
            case CharSequence text -> element != null && text.toString().contains(element.toString());
            default ->
                throw new IllegalArgumentException("Cannot use 'contains:' on " + container.getClass().getName());
        };
    }

    private static boolean containsInCollection(Collection<?> collection, Object element) {
        try {
            if (collection.contains(element)) {
                return true;
            }
        } catch (NullPointerException | ClassCastException _) {
            // Immutable collections (List.of, Set.of) reject null lookups; fall
            // through to the linear search below.
        }
        if (element instanceof Number) {
            for (Object candidate : collection) {
                if (NumericHelpers.isNumeric(candidate) && NumericHelpers.compareNumeric(candidate, element) == 0) {
                    return true;
                }
            }
        }
        return false;
    }

    /// Unmodifiable union view over several sets.
    private static final class UnionSet<T> extends AbstractSet<T> {

        private final List<Set<? extends T>> members;
        private Set<T> materialized;

        UnionSet(List<Set<? extends T>> members) {
            this.members = members;
        }

        @Override
        public boolean contains(Object o) {
            for (Set<? extends T> member : members) {
                if (containsValue(member, o)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public Iterator<T> iterator() {
            return Collections.unmodifiableSet(materialize()).iterator();
        }

        @Override
        public int size() {
            return materialize().size();
        }

        private Set<T> materialize() {
            if (materialized == null) {
                Set<T> result = new LinkedHashSet<>();
                for (Set<? extends T> member : members) {
                    result.addAll(member);
                }
                materialized = result;
            }
            return materialized;
        }
    }
}
