package ca.calctool.math;

import java.util.ArrayList;
import java.util.List;

/**
 * AST 节点。
 *
 * <p>{@link Node#hasPi()} 用于角度判定：三角函数实参子树里出现 π 就按弧度算（方案 §4.3）。
 */
public abstract class Nodes {

    private Nodes() {
    }

    public abstract static class Node {
        public abstract boolean hasPi();
    }

    public static final class Num extends Node {
        public final Value value;

        public Num(Value value) {
            this.value = value;
        }

        @Override
        public boolean hasPi() {
            return false;
        }
    }

    public static final class Ident extends Node {
        public final String name;

        public Ident(String name) {
            this.name = name;
        }

        @Override
        public boolean hasPi() {
            return Builtins.isPi(name);
        }
    }

    public static final class Unary extends Node {
        public final char op;
        public final Node child;

        public Unary(char op, Node child) {
            this.op = op;
            this.child = child;
        }

        @Override
        public boolean hasPi() {
            return child.hasPi();
        }
    }

    public static final class Binary extends Node {
        public final char op;
        public final Node left;
        public final Node right;
        public final boolean implicit;

        public Binary(char op, Node left, Node right, boolean implicit) {
            this.op = op;
            this.left = left;
            this.right = right;
            this.implicit = implicit;
        }

        @Override
        public boolean hasPi() {
            return left.hasPi() || right.hasPi();
        }
    }

    /** 后缀：`!` 或 `%`（百分号）。 */
    public static final class Postfix extends Node {
        public final char op;
        public final Node child;

        public Postfix(char op, Node child) {
            this.op = op;
            this.child = child;
        }

        @Override
        public boolean hasPi() {
            return child.hasPi();
        }
    }

    public static final class Call extends Node {
        public final String name;
        public final List<Node> args;
        private final boolean pi;

        public Call(String name, List<Node> args) {
            this.name = name;
            this.args = args;
            boolean any = false;
            for (int i = 0; i < args.size(); i++) {
                if (args.get(i).hasPi()) {
                    any = true;
                    break;
                }
            }
            this.pi = any;
        }

        @Override
        public boolean hasPi() {
            return pi;
        }
    }

    /** 角度单位后缀：`sin(30deg)` / `sin(1rad)`。 */
    public static final class Unit extends Node {
        public final boolean radians;
        public final Node child;

        public Unit(boolean radians, Node child) {
            this.radians = radians;
            this.child = child;
        }

        @Override
        public boolean hasPi() {
            return child.hasPi();
        }
    }

    /** 便捷构造。 */
    public static Node binary(char op, Node l, Node r) {
        return new Binary(op, l, r, false);
    }
}
