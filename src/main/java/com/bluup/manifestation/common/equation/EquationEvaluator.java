package com.bluup.manifestation.common.equation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

public final class EquationEvaluator {
    public static final int MAX_VALUES = 6;
    public static final int MAX_VALUE_NAME_CHARS = 12;

    private static final Set<String> FUNCTIONS = Set.of(
        "sin", "cos", "tan", "asin", "acos", "atan", "sqrt", "abs", "exp", "log",
        "floor", "ceil", "round", "min", "max", "pow", "mod"
    );
    private static final Set<String> BUILT_IN_NAMES = Set.of("t", "u", "path", "sweep", "time", "pi", "e");

    public interface CompiledExpression {
        double eval(double t, double u, double time);
    }

    public interface Program {
        void eval(double t, double u, double time, double[] out);
    }

    public static final class Values {
        public static final Values NONE = new Values(List.of(), List.of(), new boolean[0]);

        private final List<String> names;
        private final List<Node> nodes;
        private final boolean[] usesTime;
        private final Map<String, Integer> slots = new HashMap<>();

        private Values(List<String> names, List<Node> nodes, boolean[] usesTime) {
            this.names = names;
            this.nodes = nodes;
            this.usesTime = usesTime;
            for (int i = 0; i < names.size(); i++) {
                slots.put(names.get(i), i);
            }
        }

        public int size() {
            return names.size();
        }

        public String name(int index) {
            return names.get(index);
        }

        public boolean isEmpty() {
            return names.isEmpty();
        }
    }

    public static final class ValueException extends IllegalArgumentException {
        public final int index;
        public final String name;

        ValueException(int index, String name, String code) {
            super(code);
            this.index = index;
            this.name = name;
        }
    }

    private EquationEvaluator() {
    }

    public static List<String> splitValueEntries(String source) {
        ArrayList<String> out = new ArrayList<>();
        if (source == null) {
            return out;
        }
        for (String raw : source.split("[;\\n]")) {
            String entry = raw.trim();
            if (!entry.isEmpty()) {
                out.add(entry);
            }
        }
        return out;
    }

    public static Values parseValues(String source) {
        List<String> entries = splitValueEntries(source);
        if (entries.isEmpty()) {
            return Values.NONE;
        }
        if (entries.size() > MAX_VALUES) {
            throw new ValueException(MAX_VALUES, "", "too_many_values");
        }
        ArrayList<String> names = new ArrayList<>();
        ArrayList<Node> nodes = new ArrayList<>();
        boolean[] usesTime = new boolean[entries.size()];
        Map<String, Integer> known = new HashMap<>();
        for (int i = 0; i < entries.size(); i++) {
            String entry = entries.get(i);
            int eq = entry.indexOf('=');
            if (eq < 0) {
                throw new ValueException(i, "", "value_missing_equals");
            }
            String name = entry.substring(0, eq).trim().toLowerCase(Locale.ROOT);
            String expr = entry.substring(eq + 1).trim();
            checkValueName(i, name, known);
            if (expr.isEmpty()) {
                throw new ValueException(i, name, "empty_expression");
            }
            if (expr.length() > EquationParticleConfig.MAX_EXPR_CHARS) {
                throw new ValueException(i, name, "equation_too_long");
            }
            Node node;
            try {
                node = new Parser(expr, known).parse();
            } catch (IllegalArgumentException ex) {
                throw new ValueException(i, name, ex.getMessage());
            }
            boolean[] time = {false};
            walk(node, n -> {
                if (n instanceof VarNode v && "time".equals(v.symbol())) {
                    time[0] = true;
                } else if (n instanceof ValueRef ref && usesTime[ref.slot()]) {
                    time[0] = true;
                }
            });
            usesTime[i] = time[0];
            known.put(name, i);
            names.add(name);
            nodes.add(node);
        }
        return new Values(List.copyOf(names), List.copyOf(nodes), usesTime);
    }

    private static void checkValueName(int index, String name, Map<String, Integer> known) {
        if (name.isEmpty()) {
            throw new ValueException(index, name, "value_missing_name");
        }
        if (name.length() > MAX_VALUE_NAME_CHARS) {
            throw new ValueException(index, name, "value_name_too_long");
        }
        boolean shapeOk = Character.isLetter(name.charAt(0)) && name.charAt(0) < 128 && !name.contains("__");
        for (int c = 0; c < name.length() && shapeOk; c++) {
            char ch = name.charAt(c);
            shapeOk = ch < 128 && (Character.isLetterOrDigit(ch) || ch == '_');
        }
        if (!shapeOk) {
            throw new ValueException(index, name, "value_bad_name");
        }
        if (BUILT_IN_NAMES.contains(name) || FUNCTIONS.contains(name)) {
            throw new ValueException(index, name, "value_reserved_name");
        }
        if (known.containsKey(name)) {
            throw new ValueException(index, name, "value_duplicate_name");
        }
    }

    public static CompiledExpression compile(String expression) {
        return compile(expression, Values.NONE);
    }

    public static CompiledExpression compile(String expression, Values values) {
        Program program = compileProgram(values, expression);
        return (t, u, time) -> {
            double[] out = new double[1];
            program.eval(t, u, time, out);
            return out[0];
        };
    }

    public static Program compileProgram(Values values, String... expressions) {
        Node[] roots = new Node[expressions.length];
        boolean[] needed = new boolean[values.size()];
        for (int i = 0; i < expressions.length; i++) {
            roots[i] = parse(expressions[i], values);
            markNeeded(roots[i], values, needed);
        }
        int count = 0;
        for (boolean b : needed) {
            if (b) {
                count++;
            }
        }
        int[] order = new int[count];
        for (int i = 0, k = 0; i < needed.length; i++) {
            if (needed[i]) {
                order[k++] = i;
            }
        }
        Node[] valueNodes = values.nodes.toArray(new Node[0]);
        int slotCount = values.size();
        return (t, u, time, out) -> {
            double[] slots = slotCount == 0 ? null : new double[slotCount];
            for (int slot : order) {
                slots[slot] = valueNodes[slot].eval(t, u, time, slots);
            }
            for (int i = 0; i < roots.length; i++) {
                double v = roots[i].eval(t, u, time, slots);
                if (!Double.isFinite(v)) {
                    throw new IllegalArgumentException("non_finite_result");
                }
                out[i] = v;
            }
        };
    }

    private static void markNeeded(Node root, Values values, boolean[] needed) {
        walk(root, n -> {
            if (n instanceof ValueRef ref && !needed[ref.slot()]) {
                needed[ref.slot()] = true;
                markNeeded(values.nodes.get(ref.slot()), values, needed);
            }
        });
    }

    private static Node parse(String expression, Values values) {
        if (expression == null || expression.isBlank()) {
            throw new IllegalArgumentException("empty_expression");
        }
        return new Parser(expression, values.slots).parse();
    }

    public static String toGlsl(String expression) {
        return toGlsl(expression, Values.NONE);
    }

    public static String toGlsl(String expression, Values values) {
        Node root = parse(expression, values);
        StringBuilder out = new StringBuilder(expression.length() * 2);
        root.glsl(out);
        return out.toString();
    }

    public static String valuesGlsl(Values values) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < values.size(); i++) {
            out.append("float ").append(glslValueName(values.name(i))).append(" = ");
            values.nodes.get(i).glsl(out);
            out.append(";\n");
        }
        return out.toString();
    }

    public static boolean usesTime(String expression, Values values) {
        boolean[] found = {false};
        walk(parse(expression, values), n -> {
            if (n instanceof VarNode v && "time".equals(v.symbol())) {
                found[0] = true;
            } else if (n instanceof ValueRef ref && values.usesTime[ref.slot()]) {
                found[0] = true;
            }
        });
        return found[0];
    }

    private static String glslValueName(String name) {
        return "mv_" + name;
    }

    private static void walk(Node node, Consumer<Node> visit) {
        visit.accept(node);
        node.forEachChild(child -> walk(child, visit));
    }

    private interface Node {
        double eval(double t, double u, double time, double[] values);

        void glsl(StringBuilder out);

        default void forEachChild(Consumer<Node> visit) {
        }
    }

    private static String glslFloat(double value) {
        double v = Double.isNaN(value) ? 0.0 : Math.max(-3.0e38, Math.min(3.0e38, value));
        return String.format(Locale.ROOT, "%.9e", v);
    }

    private record NumberNode(double value) implements Node {
        @Override
        public double eval(double t, double u, double time, double[] values) {
            return value;
        }

        @Override
        public void glsl(StringBuilder out) {
            out.append('(').append(glslFloat(value)).append(')');
        }
    }

    private record VarNode(String symbol) implements Node {
        @Override
        public double eval(double t, double u, double time, double[] values) {
            return switch (symbol) {
                case "t", "path" -> t;
                case "u", "sweep" -> u;
                case "time" -> time;
                default -> throw new IllegalStateException("Unexpected variable: " + symbol);
            };
        }

        @Override
        public void glsl(StringBuilder out) {
            out.append(switch (symbol) {
                case "t", "path" -> "t";
                case "u", "sweep" -> "u";
                case "time" -> "time";
                default -> throw new IllegalStateException("Unexpected variable: " + symbol);
            });
        }
    }

    private record ValueRef(int slot, String name) implements Node {
        @Override
        public double eval(double t, double u, double time, double[] values) {
            return values[slot];
        }

        @Override
        public void glsl(StringBuilder out) {
            out.append(glslValueName(name));
        }
    }

    private record UnaryNode(char op, Node child) implements Node {
        @Override
        public double eval(double t, double u, double time, double[] values) {
            double v = child.eval(t, u, time, values);
            return op == '-' ? -v : v;
        }

        @Override
        public void glsl(StringBuilder out) {
            out.append(op == '-' ? "(-" : "(");
            child.glsl(out);
            out.append(')');
        }

        @Override
        public void forEachChild(Consumer<Node> visit) {
            visit.accept(child);
        }
    }

    private record BinaryNode(char op, Node left, Node right) implements Node {
        @Override
        public double eval(double t, double u, double time, double[] values) {
            double a = left.eval(t, u, time, values);
            double b = right.eval(t, u, time, values);
            return switch (op) {
                case '+' -> a + b;
                case '-' -> a - b;
                case '*' -> a * b;
                case '/' -> a / b;
                case '%' -> floorMod(a, b);
                case '^' -> Math.pow(a, b);
                default -> throw new IllegalStateException("Unexpected op: " + op);
            };
        }

        @Override
        public void glsl(StringBuilder out) {
            switch (op) {
                case '+', '-', '*', '/' -> {
                    out.append('(');
                    left.glsl(out);
                    out.append(' ').append(op).append(' ');
                    right.glsl(out);
                    out.append(')');
                }
                case '%' -> call(out, "mod", left, right);
                case '^' -> call(out, "m_pow", left, right);
                default -> throw new IllegalStateException("Unexpected op: " + op);
            }
        }

        @Override
        public void forEachChild(Consumer<Node> visit) {
            visit.accept(left);
            visit.accept(right);
        }
    }

    private static void call(StringBuilder out, String fn, Node... args) {
        out.append(fn).append('(');
        for (int i = 0; i < args.length; i++) {
            if (i > 0) {
                out.append(", ");
            }
            args[i].glsl(out);
        }
        out.append(')');
    }

    private record FuncNode(String name, List<Node> args) implements Node {
        @Override
        public double eval(double t, double u, double time, double[] values) {
            return switch (name) {
                case "sin" -> Math.sin(args.get(0).eval(t, u, time, values));
                case "cos" -> Math.cos(args.get(0).eval(t, u, time, values));
                case "tan" -> Math.tan(args.get(0).eval(t, u, time, values));
                case "asin" -> Math.asin(args.get(0).eval(t, u, time, values));
                case "acos" -> Math.acos(args.get(0).eval(t, u, time, values));
                case "atan" -> Math.atan(args.get(0).eval(t, u, time, values));
                case "sqrt" -> Math.sqrt(args.get(0).eval(t, u, time, values));
                case "abs" -> Math.abs(args.get(0).eval(t, u, time, values));
                case "exp" -> Math.exp(args.get(0).eval(t, u, time, values));
                case "log" -> Math.log(args.get(0).eval(t, u, time, values));
                case "floor" -> Math.floor(args.get(0).eval(t, u, time, values));
                case "ceil" -> Math.ceil(args.get(0).eval(t, u, time, values));
                case "round" -> Math.rint(args.get(0).eval(t, u, time, values));
                case "min" -> Math.min(args.get(0).eval(t, u, time, values), args.get(1).eval(t, u, time, values));
                case "max" -> Math.max(args.get(0).eval(t, u, time, values), args.get(1).eval(t, u, time, values));
                case "pow" -> Math.pow(args.get(0).eval(t, u, time, values), args.get(1).eval(t, u, time, values));
                case "mod" -> floorMod(args.get(0).eval(t, u, time, values), args.get(1).eval(t, u, time, values));
                default -> throw new IllegalArgumentException("unknown_function");
            };
        }

        @Override
        public void glsl(StringBuilder out) {
            String fn = switch (name) {
                case "sin", "cos", "tan", "asin", "acos", "atan", "sqrt", "abs", "exp", "log",
                    "floor", "ceil", "min", "max", "mod" -> name;
                case "round" -> "roundEven";
                case "pow" -> "m_pow";
                default -> throw new IllegalArgumentException("unknown_function");
            };
            call(out, fn, args.toArray(new Node[0]));
        }

        @Override
        public void forEachChild(Consumer<Node> visit) {
            args.forEach(visit);
        }
    }

    private static double floorMod(double a, double b) {
        return a - b * Math.floor(a / b);
    }

    private static final class Parser {
        private final List<Token> tokens;
        private final Map<String, Integer> values;
        private int index;

        private Parser(String expression, Map<String, Integer> values) {
            this.tokens = tokenize(expression);
            this.values = values;
        }

        private Node parse() {
            Node out = parseExpression();
            expect(TokenType.EOF);
            return out;
        }

        private Node parseExpression() {
            Node left = parseTerm();
            while (matchSymbol('+') || matchSymbol('-')) {
                char op = previous().symbol;
                Node right = parseTerm();
                left = new BinaryNode(op, left, right);
            }
            return left;
        }

        private Node parseTerm() {
            Node left = parsePower();
            while (matchSymbol('*') || matchSymbol('/') || matchSymbol('%')) {
                char op = previous().symbol;
                Node right = parsePower();
                left = new BinaryNode(op, left, right);
            }
            return left;
        }

        private Node parsePower() {
            Node left = parseUnary();
            if (matchSymbol('^')) {
                Node right = parsePower();
                return new BinaryNode('^', left, right);
            }
            return left;
        }

        private Node parseUnary() {
            if (matchSymbol('+') || matchSymbol('-')) {
                char op = previous().symbol;
                return new UnaryNode(op, parseUnary());
            }
            return parsePrimary();
        }

        private Node parsePrimary() {
            if (match(TokenType.NUMBER)) {
                return new NumberNode(previous().number);
            }
            if (match(TokenType.IDENT)) {
                String name = previous().text;
                if ("t".equals(name) || "u".equals(name) || "time".equals(name)) {
                    return new VarNode(name);
                }
                if ("path".equals(name)) {
                    return new VarNode("path");
                }
                if ("sweep".equals(name)) {
                    return new VarNode("sweep");
                }
                if ("pi".equals(name)) {
                    return new NumberNode(Math.PI);
                }
                if ("e".equals(name)) {
                    return new NumberNode(Math.E);
                }
                Integer slot = values.get(name);
                if (slot != null) {
                    return new ValueRef(slot, name);
                }
                if (!checkSymbol('(')) {
                    throw error(FUNCTIONS.contains(name) ? "expected_symbol_(" : "unknown_name_" + name);
                }
                if (!FUNCTIONS.contains(name)) {
                    throw error("unknown_function_" + name);
                }

                expectSymbol('(');
                ArrayList<Node> args = new ArrayList<>();
                if (!checkSymbol(')')) {
                    do {
                        args.add(parseExpression());
                    } while (matchSymbol(','));
                }
                expectSymbol(')');
                validateArity(name, args.size());
                return new FuncNode(name, args);
            }
            if (matchSymbol('(')) {
                Node inner = parseExpression();
                expectSymbol(')');
                return inner;
            }
            throw error("unexpected_token");
        }

        private void validateArity(String name, int size) {
            int expected = switch (name) {
                case "min", "max", "pow", "mod" -> 2;
                default -> 1;
            };
            if (size != expected) {
                throw error("invalid_arity");
            }
        }

        private boolean match(TokenType type) {
            if (!check(type)) {
                return false;
            }
            index++;
            return true;
        }

        private boolean check(TokenType type) {
            return peek().type == type;
        }

        private boolean matchSymbol(char symbol) {
            if (!checkSymbol(symbol)) {
                return false;
            }
            index++;
            return true;
        }

        private boolean checkSymbol(char symbol) {
            Token token = peek();
            return token.type == TokenType.SYMBOL && token.symbol == symbol;
        }

        private void expect(TokenType type) {
            if (!match(type)) {
                throw error("expected_" + type.name().toLowerCase(Locale.ROOT));
            }
        }

        private void expectSymbol(char symbol) {
            if (!matchSymbol(symbol)) {
                throw error("expected_symbol_" + symbol);
            }
        }

        private Token previous() {
            return tokens.get(index - 1);
        }

        private Token peek() {
            return tokens.get(index);
        }

        private IllegalArgumentException error(String code) {
            return new IllegalArgumentException(code + "_at_" + index);
        }
    }

    private enum TokenType {
        NUMBER,
        IDENT,
        SYMBOL,
        EOF
    }

    private record Token(TokenType type, String text, double number, char symbol) {
        private static Token number(double value) {
            return new Token(TokenType.NUMBER, "", value, '\0');
        }

        private static Token ident(String text) {
            return new Token(TokenType.IDENT, text, 0.0, '\0');
        }

        private static Token symbol(char symbol) {
            return new Token(TokenType.SYMBOL, "", 0.0, symbol);
        }

        private static Token eof() {
            return new Token(TokenType.EOF, "", 0.0, '\0');
        }
    }

    private static List<Token> tokenize(String expression) {
        ArrayList<Token> out = new ArrayList<>();
        int i = 0;
        while (i < expression.length()) {
            char ch = expression.charAt(i);
            if (Character.isWhitespace(ch)) {
                i++;
                continue;
            }
            if (Character.isDigit(ch) || ch == '.') {
                int start = i;
                i++;
                while (i < expression.length()) {
                    char c = expression.charAt(i);
                    if (Character.isDigit(c) || c == '.') {
                        i++;
                        continue;
                    }
                    if ((c == 'e' || c == 'E') && i + 1 < expression.length()) {
                        char n = expression.charAt(i + 1);
                        if (Character.isDigit(n) || n == '+' || n == '-') {
                            i += 2;
                            while (i < expression.length() && Character.isDigit(expression.charAt(i))) {
                                i++;
                            }
                            continue;
                        }
                    }
                    break;
                }
                String num = expression.substring(start, i);
                double value;
                try {
                    value = Double.parseDouble(num);
                } catch (NumberFormatException ex) {
                    throw new IllegalArgumentException("bad_number");
                }
                out.add(Token.number(value));
                continue;
            }
            if (Character.isLetter(ch) || ch == '_') {
                int start = i;
                i++;
                while (i < expression.length()) {
                    char c = expression.charAt(i);
                    if (Character.isLetterOrDigit(c) || c == '_') {
                        i++;
                    } else {
                        break;
                    }
                }
                out.add(Token.ident(expression.substring(start, i).toLowerCase(Locale.ROOT)));
                continue;
            }
            if ("+-*/%^(),".indexOf(ch) >= 0) {
                out.add(Token.symbol(ch));
                i++;
                continue;
            }
            throw new IllegalArgumentException("bad_char_" + ch);
        }
        out.add(Token.eof());
        return out;
    }
}
