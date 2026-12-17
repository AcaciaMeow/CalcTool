// SPDX-License-Identifier: MPL-2.0

package ca.calctool.math;

import static ca.calctool.Lang.tr;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 用户自定义函数表。
 *
 * <p>同名函数可以定义多个“参数个数不同”的版本（重载），调用时按实参个数匹配；
 * 同一个名字、同一个参数个数再次定义就是覆盖。
 *
 * <p>定义时就编译成 AST，调用时只做参数绑定；表达式里引用的函数在求值那一刻才查表，
 * 所以"后期绑定"（定义之后才出现的函数也能被已定义的函数调用到）是自然成立的。
 */
public final class UserFunctions {

    public static final int MAX_PARAMS = 127;
    public static final int MAX_BODY = 200;
    public static final int MAX_NAME = 32;
    public static final int MAX_DEPTH = 32;

    /** 与 {@code /c} 子命令冲突的名字。 */
    public static final List<String> SUBCOMMANDS =
            Collections.unmodifiableList(
                    Arrays.asList(
                            "def",
                            "del",
                            "listnative",
                            "listcustom",
                            "signal",
                            "signallist",
                            "config",
                            "reload",
                            "help",
                            "testcases",
                            "factor",
                            "here",
                            "look"));

    private final Map<String, String> conflicts = new LinkedHashMap<>();
    private final List<String> disabled = new ArrayList<>();
    private final java.util.Set<String> invoked = new java.util.LinkedHashSet<>();

    public static boolean isCommand(String name) {
        String key = name.toLowerCase(java.util.Locale.ROOT);
        return SUBCOMMANDS.contains(key) || "listbase".equals(key);
    }

    private static String conflictKey(String name) {
        return isCommand(name) ? name.toLowerCase(java.util.Locale.ROOT) : name;
    }

    // Keep the original definitions for migration, but never compile or register them.
    public void loadDefinition(String name, String[] params, String body, String source) {
        if (isCommand(name) || Builtins.isFunction(name) || Builtins.isConstant(name)) {
            conflicts.putIfAbsent(conflictKey(name), name);
            disabled.add(source);
        } else define(name, params, body);
    }

    public List<String> disabledDefinitions() {
        return Collections.unmodifiableList(disabled);
    }

    // Preview snapshots contain no conflicts, so typing can never consume a warning.
    public void invoked(String name) {
        if (conflicts.isEmpty()) return;
        String conflict = conflicts.get(conflictKey(name));
        if (conflict != null) invoked.add(conflict);
    }

    public List<String> takeConflicts() {
        if (invoked.isEmpty()) return Collections.emptyList();
        List<String> names = new ArrayList<>(invoked);
        invoked.clear();
        return names;
    }

    /** 一个已定义函数。 */
    public static final class Function {
        public final String name;
        public final String[] params;
        public final String body;
        final Nodes.Node ast;

        Function(String name, String[] params, String body, Nodes.Node ast) {
            this.name = name;
            this.params = params;
            this.body = body;
            this.ast = ast;
        }

        public int arity() {
            return params.length;
        }

        /** 存盘用的原文（不含表达式）。 */
        public String signature() {
            StringBuilder sb = new StringBuilder(name);
            if (params.length > 0) {
                sb.append('(');
                for (int i = 0; i < params.length; i++) {
                    if (i > 0) {
                        sb.append(',');
                    }
                    sb.append(params[i]);
                }
                sb.append(')');
            }
            return sb.toString();
        }
    }

    /** 名字 → 该名字的全部重载（按参数个数升序）。 */
    private final Map<String, List<Function>> functions =
            new LinkedHashMap<String, List<Function>>();

    private UserFunctions cached;
    private int count;

    public java.util.Set<String> names() {
        return Collections.unmodifiableSet(functions.keySet());
    }

    // Published to the preview worker. Only the main thread modifies the live table.
    public UserFunctions snapshot() {
        if (cached != null) return cached;
        UserFunctions copy = new UserFunctions();
        for (Map.Entry<String, List<Function>> e : functions.entrySet())
            copy.functions.put(e.getKey(), new ArrayList<>(e.getValue()));
        copy.count = count;
        return cached = copy;
    }

    public boolean has(String name) {
        return functions.containsKey(name);
    }

    /** 有没有零参版本：零参函数在表达式里可以像变量一样直接用（{@code a}、{@code a*2}）。 */
    public boolean isZeroArg(String name) {
        return get(name, 0) != null;
    }

    /** 取指定参数个数的重载；没有就是 null。 */
    public Function get(String name, int arity) {
        List<Function> list = functions.get(name);
        if (list == null) {
            return null;
        }
        for (Function f : list) {
            if (f.params.length == arity) {
                return f;
            }
        }
        return null;
    }

    public boolean hasArity(String name, int arity) {
        return get(name, arity) != null;
    }

    /** 某个名字下所有重载，按参数个数升序；没有就是空表。 */
    public List<Function> overloads(String name) {
        List<Function> list = functions.get(name);
        return list == null
                ? Collections.<Function>emptyList()
                : Collections.unmodifiableList(list);
    }

    /** 调用报错用的参数个数说明，例如 {@code 1、2 个}。 */
    public String arityText(String name) {
        List<Function> list = overloads(name);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) {
                sb.append(i == list.size() - 1 ? tr("definition.or") : tr("definition.separator"));
            }
            sb.append(list.get(i).params.length);
        }
        return tr("definition.count", sb);
    }

    /** 定义总数（重载分别计数）。 */
    public int size() {
        return count;
    }

    /** 所有定义，按名字首次出现的顺序、同名字按参数个数升序。 */
    public List<Function> all() {
        List<Function> flat = new ArrayList<Function>();
        for (List<Function> list : functions.values()) {
            flat.addAll(list);
        }
        return flat;
    }

    public void clear() {
        cached = null;
        count = 0;
        functions.clear();
        conflicts.clear();
        disabled.clear();
        invoked.clear();
    }

    /**
     * 定义/覆盖一个函数，逐条执行 §6.2 的校验。
     *
     * @throws CalcException 校验失败，调用方把 message 原样显示给玩家
     */
    public Function define(String name, String[] params, String body) {
        checkName(name);
        if (Builtins.isFunction(name)) {
            throw CalcException.badArgs(tr("definition.builtin", name));
        }
        if (Builtins.isConstant(name)) {
            throw CalcException.badArgs(tr("definition.constant", name));
        }
        if ("ans".equals(name)) {
            throw CalcException.badArgs(tr("definition.reserved"));
        }
        if (isCommand(name)) {
            throw CalcException.badArgs(tr("definition.conflict"));
        }
        if (params == null) {
            params = new String[0];
        }
        if (params.length > MAX_PARAMS) {
            throw CalcException.badArgs(tr("definition.limit", MAX_PARAMS));
        }
        for (int i = 0; i < params.length; i++) {
            checkName(params[i]);
            for (int j = 0; j < i; j++) {
                if (params[j].equals(params[i])) {
                    throw CalcException.badArgs(tr("definition.duplicate", params[i]));
                }
            }
        }
        if (body == null || body.trim().isEmpty()) {
            throw CalcException.badArgs(tr("definition.expression"));
        }
        if (body.length() > MAX_BODY) {
            throw CalcException.badArgs(tr("definition.length", MAX_BODY));
        }
        if (body.contains("~~") || body.contains("@@")) {
            throw CalcException.badArgs(tr("definition.shortcut"));
        }

        final String[] paramNames = params;
        final UserFunctions table = this;
        final String selfName = name;
        Parser.Symbols symbols =
                new Parser.Symbols() {
                    @Override
                    public boolean isFunction(String n) {
                        // 名字本身先当成"已存在的函数"，这样 body 里的自引用能解析出来，
                        // 再由下面的 usesName 报"函数不能调用自己"（§6.2 第 9 条）
                        if (selfName.equals(n) && paramNames.length > 0) {
                            return true;
                        }
                        if (Builtins.isFunction(n)) {
                            return true;
                        }
                        for (Function f : table.overloads(n)) {
                            if (f.params.length > 0) {
                                return true;
                            }
                        }
                        return false;
                    }

                    @Override
                    public boolean isValue(String n) {
                        if (selfName.equals(n) && paramNames.length == 0) {
                            return true;
                        }
                        if (Builtins.isConstant(n) || "ans".equals(n)) {
                            return true;
                        }
                        for (String p : paramNames) {
                            if (p.equals(n)) {
                                return true;
                            }
                        }
                        return table.isZeroArg(n);
                    }
                };

        Nodes.Node ast;
        try {
            ast = Parser.parse(Lexer.normalize(body), symbols);
        } catch (CalcException error) {
            throw CalcException.badArgs(tr("definition.syntax", error.getMessage()));
        }
        if (usesName(ast, name)) {
            throw CalcException.badArgs(tr("definition.recursion"));
        }
        cached = null;
        Function function = new Function(name, params.clone(), body, ast);

        List<Function> list = functions.get(name);
        if (list == null) {
            list = new ArrayList<Function>();
            functions.put(name, list);
        }
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).params.length == params.length) {
                list.set(i, function); // 同参数个数：覆盖
                return function;
            }
        }
        count++;
        list.add(function);
        Collections.sort(
                list,
                new Comparator<Function>() {
                    @Override
                    public int compare(Function a, Function b) {
                        return Integer.compare(a.params.length, b.params.length);
                    }
                });
        return function;
    }

    /** 删除某个名字的全部版本；返回删掉了几个。 */
    public int delete(String name) {
        List<Function> list = functions.remove(name);
        if (list == null) return 0;
        cached = null;
        count -= list.size();
        return list.size();
    }

    private static void checkName(String name) {
        if (name == null || name.isEmpty()) {
            throw CalcException.badArgs(tr("definition.empty"));
        }
        if (name.length() > MAX_NAME) {
            throw CalcException.badArgs(tr("definition.name_length", MAX_NAME));
        }
        char first = name.charAt(0);
        if (!(isLetter(first) || first == '_')) {
            throw CalcException.badArgs(tr("definition.identifier"));
        }
        for (int i = 1; i < name.length(); i++) {
            char c = name.charAt(i);
            if (!(isLetter(c) || (c >= '0' && c <= '9') || c == '_')) {
                throw CalcException.badArgs(tr("definition.identifier"));
            }
        }
    }

    private static boolean isLetter(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    /** 表达式里是否引用了某个名字（用来拒绝直接自引用）。 */
    static boolean usesName(Nodes.Node node, String name) {
        if (node instanceof Nodes.Ident) {
            return name.equals(((Nodes.Ident) node).name);
        }
        if (node instanceof Nodes.Call) {
            Nodes.Call c = (Nodes.Call) node;
            if (name.equals(c.name)) {
                return true;
            }
            for (Nodes.Node arg : c.args) {
                if (usesName(arg, name)) {
                    return true;
                }
            }
            return false;
        }
        if (node instanceof Nodes.Unary) {
            return usesName(((Nodes.Unary) node).child, name);
        }
        if (node instanceof Nodes.Postfix) {
            return usesName(((Nodes.Postfix) node).child, name);
        }
        if (node instanceof Nodes.Unit) {
            return usesName(((Nodes.Unit) node).child, name);
        }
        if (node instanceof Nodes.Binary) {
            Nodes.Binary b = (Nodes.Binary) node;
            return usesName(b.left, name) || usesName(b.right, name);
        }
        return false;
    }
}
