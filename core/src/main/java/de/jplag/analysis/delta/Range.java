package de.jplag.analysis.delta;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

/**
 * Represents a half open range like {@code [0, 5)}
 * @param start the start index, must be greater than 0 and inclusive in the range
 * @param end the end index, must be greater than 0 and will be exclusive in the range
 */
public record Range(int start, int end) implements Comparable<Range> {
    private static final Comparator<Range> ORDER = Comparator.comparingInt(Range::start).thenComparingInt(Range::end);

    /**
     * Creates a half-open range, which may be empty.
     * @param start the inclusive start
     * @param end the exclusive end
     * @throws IllegalArgumentException if either bound is negative or the end precedes the start
     */
    public Range {
        if (start < 0 || end < 0) {
            throw new IllegalArgumentException("range start %d and end %d must be greater than zero".formatted(start, end));
        }

        if (start > end) {
            throw new IllegalArgumentException("range start %d must be before end %d".formatted(start, end));
        }
    }

    /**
     * Creates a range from a start and a length.
     * @param start the inclusive start
     * @param length the number of indices
     * @return the resulting range
     */
    public static Range withLength(int start, int length) {
        return new Range(start, Math.addExact(start, length));
    }

    /**
     * @return the number of indices in this range
     */
    public int length() {
        return this.end - this.start;
    }

    /**
     * @return whether this range contains no indices
     */
    public boolean isEmpty() {
        return this.start == this.end;
    }

    /**
     * @param index the index to test
     * @return whether the index is within the half-open bounds
     */
    public boolean contains(int index) {
        return this.start <= index && index < this.end;
    }

    /**
     * @param other the range to test
     * @return whether both bounds lie within this range
     */
    public boolean contains(Range other) {
        return this.start <= other.start() && other.end() <= this.end;
    }

    /**
     * @param other the range to test
     * @return whether the ranges overlap
     */
    public boolean overlaps(Range other) {
        return Math.max(this.start, other.start()) < Math.min(this.end, other.end());
    }

    /**
     * @param other the range to test
     * @return whether one range ends exactly where the other starts
     */
    public boolean isAdjacentTo(Range other) {
        return this.end == other.start() || other.end() == this.start;
    }

    /**
     * @param other the range to test
     * @return whether this range ends at or before the other starts
     */
    public boolean isBefore(Range other) {
        return this.end <= other.start();
    }

    /**
     * Shifts both bounds by the same amount.
     * @param offset the signed displacement
     * @return the displaced range
     */
    public Range shift(int offset) {
        return new Range(Math.addExact(this.start, offset), Math.addExact(this.end, offset));
    }

    /**
     * @param other the range to include
     * @return the smallest range covering both ranges
     */
    public Range span(Range other) {
        return new Range(Math.min(this.start, other.start()), Math.max(this.end, other.end()));
    }

    /**
     * @param other the following range
     * @return the range between these ranges, possibly empty
     * @throws IllegalArgumentException if this range does not precede the other
     */
    public Range gapTo(Range other) {
        if (!isBefore(other)) {
            throw new IllegalArgumentException("Expected %s to precede %s".formatted(this, other));
        }

        return new Range(this.end, other.start());
    }

    /**
     * @param other the range to intersect
     * @return the overlapping range if one exists
     */
    public Optional<Range> intersection(Range other) {
        if (!overlaps(other)) {
            return Optional.empty();
        }

        return Optional.of(new Range(Math.max(this.start, other.start()), Math.min(this.end, other.end())));
    }

    /**
     * @return the indices within the half-open bounds, in ascending order
     */
    public IntStream indices() {
        return IntStream.range(this.start, this.end);
    }

    // TODO: Some form of .zip may be nice too, but java makes this a little ugly

    /**
     * @param list the source list
     * @param <T> the element type
     * @return a view backed by the source list
     */
    public <T> List<T> subList(List<T> list) {
        return list.subList(this.start, this.end);
    }

    @Override
    public int compareTo(Range other) {
        return ORDER.compare(this, other);
    }
}
