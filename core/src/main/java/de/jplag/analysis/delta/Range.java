package de.jplag.analysis.delta;

import java.util.Comparator;

/**
 * Represents a half open range.
 * @param start the start index, must be greater than 0 and inclusive in the range
 * @param end the end index, must be greater than 0 and will be exclusive in the range
 */
public record Range(int start, int end) implements Comparable<Range> {
    private static final Comparator<Range> ORDER = Comparator.comparingInt(Range::start).thenComparingInt(Range::end);

    public Range {
        if (start < 0 || end < 0) {
            throw new IllegalArgumentException("range start %d and end %d must be greater than zero".formatted(start, end));
        }

        if (start > end) {
            throw new IllegalArgumentException("range start %d must be before end %d".formatted(start, end));
        }
    }

    public static Range withLength(int start, int length) {
        return new Range(start, start + length);
    }

    public int length() {
        return this.end - this.start;
    }

    public boolean isEmpty() {
        return this.length() == 0;
    }

    public boolean contains(int index) {
        return this.start <= index && index < this.end;
    }

    @Override
    public int compareTo(Range other) {
        return ORDER.compare(this, other);
    }
}
