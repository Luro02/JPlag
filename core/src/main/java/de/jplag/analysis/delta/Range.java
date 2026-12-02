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

    public Range {
        if (start < 0 || end < 0) {
            throw new IllegalArgumentException("range start %d and end %d must be greater than zero".formatted(start, end));
        }

        if (start > end) {
            throw new IllegalArgumentException("range start %d must be before end %d".formatted(start, end));
        }
    }

    public static Range withLength(int start, int length) {
        return new Range(start, Math.addExact(start, length));
    }

    public int length() {
        return this.end - this.start;
    }

    public boolean isEmpty() {
        return this.start == this.end;
    }

    public boolean contains(int index) {
        return this.start <= index && index < this.end;
    }

    public boolean contains(Range other) {
        return this.start <= other.start() && other.end() <= this.end;
    }

    public boolean overlaps(Range other) {
        return Math.max(this.start, other.start()) < Math.min(this.end, other.end());
    }

    public boolean isAdjacentTo(Range other) {
        return this.end == other.start() || other.end() == this.start;
    }

    public boolean isBefore(Range other) {
        return this.end <= other.start();
    }

    public Range shift(int offset) {
        return new Range(Math.addExact(this.start, offset), Math.addExact(this.end, offset));
    }

    public Range span(Range other) {
        return new Range(Math.min(this.start, other.start()), Math.max(this.end, other.end()));
    }

    public Range gapTo(Range other) {
        if (!isBefore(other)) {
            throw new IllegalArgumentException("Expected %s to precede %s".formatted(this, other));
        }

        return new Range(this.end, other.start());
    }

    public Optional<Range> intersection(Range other) {
        if (!overlaps(other)) {
            return Optional.empty();
        }

        return Optional.of(new Range(Math.max(this.start, other.start()), Math.min(this.end, other.end())));
    }

    public IntStream indices() {
        return IntStream.range(this.start, this.end);
    }

    // TODO: Some form of .zip may be nice too, but java makes this a little ugly

    public <T> List<T> subList(List<T> list) {
        return list.subList(this.start, this.end);
    }

    @Override
    public int compareTo(Range other) {
        return ORDER.compare(this, other);
    }
}
