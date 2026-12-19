package rasta.lang;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Fixed-domain ordinal bitset. Enum domains use variant ordinals; range domains use
 * {@code min..max} inclusive. Immutable; operations return new values.
 */
public final class RastaBitset {

    public record Domain(boolean enumDomain, String enumName, List<String> variants,
            long min, long max, int width) {
        public Domain {
            variants = variants == null ? List.of() : List.copyOf(variants);
            if (width <= 0 || width > 4096) {
                throw new RastaPanic("bitset domain width must be 1..4096, got " + width);
            }
            if (!enumDomain && max < min) {
                throw new RastaPanic("bitset range wants min <= max, got " + min + ".." + max);
            }
        }

        public static Domain enumDomain(String enumName, List<String> variants) {
            List<String> copy = List.copyOf(variants);
            return new Domain(true, enumName, copy, 0, copy.size() - 1, copy.size());
        }

        public static Domain range(long min, long max) {
            if (max < min) {
                throw new RastaPanic("bitset range wants min <= max, got " + min + ".." + max);
            }
            long width = max - min + 1;
            if (width <= 0 || width > 4096) {
                throw new RastaPanic("bitset range width must be 1..4096, got " + min + ".." + max);
            }
            return new Domain(false, null, List.of(), min, max, (int) width);
        }

        public String displayName() {
            return enumDomain ? enumName : min + ".." + max;
        }
    }

    private final Domain domain;
    private final long[] words;

    public RastaBitset(Domain domain, long[] words) {
        Objects.requireNonNull(domain, "domain");
        int wanted = wordCount(domain.width());
        if (words.length != wanted) {
            throw new RastaPanic("bitset wants " + wanted + " words, got " + words.length);
        }
        this.domain = domain;
        this.words = words.clone();
    }

    public static RastaBitset empty(Domain domain) {
        return new RastaBitset(domain, new long[wordCount(domain.width())]);
    }

    public static int wordCount(int width) {
        return (width + 63) / 64;
    }

    public Domain domain() {
        return domain;
    }

    public int width() {
        return domain.width();
    }

    public boolean isEmpty() {
        for (long word : words) {
            if (word != 0) {
                return false;
            }
        }
        return true;
    }

    public RastaBitset union(RastaBitset other) {
        sameDomain(other, "|");
        long[] out = new long[words.length];
        for (int i = 0; i < words.length; i++) {
            out[i] = words[i] | other.words[i];
        }
        return new RastaBitset(domain, out);
    }

    public RastaBitset intersect(RastaBitset other) {
        sameDomain(other, "&");
        long[] out = new long[words.length];
        for (int i = 0; i < words.length; i++) {
            out[i] = words[i] & other.words[i];
        }
        return new RastaBitset(domain, out);
    }

    public RastaBitset difference(RastaBitset other) {
        sameDomain(other, "-");
        long[] out = new long[words.length];
        for (int i = 0; i < words.length; i++) {
            out[i] = words[i] & ~other.words[i];
        }
        return new RastaBitset(domain, out);
    }

    private void sameDomain(RastaBitset other, String op) {
        if (!domain.equals(other.domain)) {
            throw new RastaPanic(op + ": bitset domain mismatch: "
                    + domain.displayName() + " and " + other.domain.displayName());
        }
    }

    public boolean contains(Object value) {
        if (value == null) {
            return false;
        }
        if (domain.enumDomain()) {
            if (!(value instanceof RastaEnumValue enumValue)) {
                throw new RastaPanic("bitset of " + domain.enumName()
                        + " membership wants an enum value, got " + RastaValues.typeName(value));
            }
            if (!enumValue.type().name().equals(domain.enumName())) {
                return false;
            }
            int index = enumValue.ordinal();
            return index >= 0 && index < domain.width() && test(index);
        }
        if (!(value instanceof Long number)) {
            throw new RastaPanic("bitset of " + domain.displayName()
                    + " membership wants Int, got " + RastaValues.typeName(value));
        }
        long index = number - domain.min();
        return index >= 0 && index < domain.width() && test((int) index);
    }

    public boolean test(int index) {
        if (index < 0 || index >= domain.width()) {
            return false;
        }
        return (words[index >>> 6] & (1L << (index & 63))) != 0;
    }

    /** Ascending set ordinals, relative to the domain. */
    public int[] ordinals() {
        int count = 0;
        for (long word : words) {
            count += Long.bitCount(word);
        }
        int[] out = new int[count];
        int at = 0;
        for (int wordIndex = 0; wordIndex < words.length; wordIndex++) {
            long word = words[wordIndex];
            while (word != 0) {
                int bit = Long.numberOfTrailingZeros(word);
                int ordinal = (wordIndex << 6) + bit;
                if (ordinal >= domain.width()) {
                    break;
                }
                out[at++] = ordinal;
                word &= word - 1;
            }
        }
        return at == count ? out : Arrays.copyOf(out, at);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof RastaBitset bitset
                && domain.equals(bitset.domain)
                && Arrays.equals(words, bitset.words);
    }

    @Override
    public int hashCode() {
        return 31 * domain.hashCode() + Arrays.hashCode(words);
    }

    @Override
    public String toString() {
        int[] bits = ordinals();
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < bits.length; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            int ordinal = bits[i];
            if (domain.enumDomain()) {
                sb.append(domain.enumName()).append('.').append(domain.variants().get(ordinal));
            } else {
                sb.append(domain.min() + ordinal);
            }
        }
        return sb.append(']').toString();
    }
}
