class LambdaExpressions {
    Runnable block() {
        return () -> {
            System.out.println("body");
        };
    }

    java.util.function.IntUnaryOperator expression() {
        return value -> value + 1;
    }

    java.util.function.IntBinaryOperator multiline() {
        return (left, right) ->
            left + right;
    }

    java.util.TreeSet<Edge> constructorArgument() {
        return new java.util.TreeSet<>((a, b) -> Double.compare(a.distance, b.distance));
    }
}

class Edge {
    double distance;
}
