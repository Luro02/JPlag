import java.util.function.IntFunction;
import java.util.function.IntUnaryOperator;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;

class MethodReferences {
    static int increment(int value) {
        return value + 1;
    }

    IntUnaryOperator reference() {
        return
                MethodReferences::increment;
    }

    IntUnaryOperator lambda() {
        return value -> increment(value + "::".length());
    }

    IntUnaryOperator boundReference() {
        return this::apply;
    }

    ToIntFunction<MethodReferences> unboundReference() {
        return MethodReferences::read;
    }

    Supplier<MethodReferences> constructorReference() {
        return MethodReferences::new;
    }

    IntFunction<int[]> arrayConstructorReference() {
        return int[]::new;
    }

    Supplier<IntUnaryOperator> nestedReference() {
        return () -> MethodReferences::increment;
    }

    IntUnaryOperator receiverCallReference() {
        return getEdit()::apply;
    }

    IntUnaryOperator movedReference() {
        IntUnaryOperator operation = MethodReferences::increment;
        return operation;
    }

    void sortedReferences() {
        IntUnaryOperator first = getEdit()::apply;
        IntUnaryOperator second = MethodReferences::increment;
        System.out.println(first.applyAsInt(4) + second.applyAsInt(5));
    }

    int apply(int value) {
        return value;
    }

    int read() {
        return 1;
    }

    MethodReferences getEdit() {
        return this;
    }
}
