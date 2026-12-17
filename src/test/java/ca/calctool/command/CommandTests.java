// SPDX-License-Identifier: MPL-2.0

package ca.calctool.command;

import ca.calctool.config.Config;
import ca.calctool.math.Env;
import ca.calctool.math.UserFunctions;
import ca.calctool.text.Shortcuts;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Command parsing, local replies and configuration persistence. */
public final class CommandTests {

    private static int passed;
    private static int failed;

    public static void main(String[] args) throws Exception {
        ca.calctool.Lang.useBundled("zh_cn");
        Path dir = Files.createTempDirectory("calctool-demo");
        Path file = dir.resolve("config/" + Config.BASE_FILE);
        List<String> log = new ArrayList<String>();

        Config config = Config.load(file, new UserFunctions(), log::add);
        show("默认配置写盘", Files.isRegularFile(file));
        show("默认函数文件写盘", Files.isRegularFile(Config.functionsPath(file)));
        show("默认预设 6 项", config.presets.size() == 6);
        show("默认位数 12", config.decimalDigits == 12);

        UserFunctions functions = new UserFunctions();
        Commands.Context ctx = new Commands.Context(new Env(), config, functions, file, log::add);

        show("定义 tri", lines(ctx, "/c def tri(x) x^2").contains("§a已定义 §ftri(x) §7共 1 个"));
        show("覆盖提示", !lines(ctx, "/c def tri(x) x^3").get(0).contains("覆盖") == false);
        lines(ctx, "/c def tri(x) x^2");
        show(
                "函数写成命令行",
                new String(Files.readAllBytes(Config.functionsPath(file)), StandardCharsets.UTF_8)
                        .contains("/c def tri(x) x^2"));
        show(
                "调用 tri 3",
                lines(ctx, "/c tri 3").get(0).equals("§ftri 3")
                        && lines(ctx, "/c tri 3").get(1).equals("§e= §f9"));
        show(
                "调用 tri(3)",
                lines(ctx, "/c tri(3)").get(0).equals("§ftri(3)")
                        && lines(ctx, "/c tri(3)").get(1).equals("§e= §f9"));
        show(
                "内置调用 /c sq 3",
                lines(ctx, "/c sq 3").get(0).equals("§fsq(3)")
                        && lines(ctx, "/c sq 3").get(1).equals("§e= §f9"));
        show("ans 写入", ctx.engine().evaluate("ans+1").primary().equals("10"));

        // 同名重载：按参数个数派发
        show("重载定义1", lines(ctx, "/c def ovl(x) x*2").get(0).contains("§a已定义 §fovl(x)"));
        show("重载定义2", lines(ctx, "/c def ovl(x,y) x+y").get(0).contains("ovl 的第 2 个版本"));
        show("重载派发1参", lines(ctx, "/c ovl 3").get(1).equals("§e= §f6"));
        show("重载派发2参", lines(ctx, "/c ovl 3 4").get(1).equals("§e= §f7"));
        show("重载参数错", lines(ctx, "/c ovl 1 2 3").get(1).contains("需要 1 或 2 个参数，给了 3 个"));
        show("同名同参覆盖", lines(ctx, "/c def ovl(x) x*10").get(0).contains("覆盖旧定义"));
        show("覆盖后生效", lines(ctx, "/c ovl 3").get(1).equals("§e= §f30"));
        show("重载列表", String.join("\n", lines(ctx, "/c listcustom")).contains("ovl(x,y)"));
        show("重载删除", lines(ctx, "/c del ovl").get(0).contains("共 2 个版本"));
        show("删除后未知", lines(ctx, "/c ovl 3").get(1).contains("未知的名字"));

        lines(ctx, "/c def a 3.5");
        show("零参变量", lines(ctx, "/c a").get(1).equals("§e= §f3.5"));
        show("变量参与表达式", ctx.engine().evaluate("a*2").primary().equals("7"));
        show("变量加括号报错", errorOf(ctx, "a()").contains("不需要括号"));

        show("内置名冲突", lines(ctx, "/c def sin(x) 1").get(0).contains("内置函数"));
        show("常量名冲突", lines(ctx, "/c def pi 1").get(0).contains("常量名"));
        show("子命令冲突", lines(ctx, "/c def help 1").get(0).contains("子命令"));
        show("未知名字", lines(ctx, "/c def f(x) y").get(0).contains("未知的名字"));
        show("参数重复", lines(ctx, "/c def g(x,x) 1").get(0).contains("参数名重复"));
        show("自引用", lines(ctx, "/c def h(x) h(x)").get(0).contains("自己"));
        show("快捷禁用", lines(ctx, "/c def k(x) ~~").get(0).contains("不能用"));
        show("缺表达式", lines(ctx, "/c def z").get(0).contains("缺少表达式"));
        show(
                "签名空格",
                lines(ctx, "/c def w(x, y) x + y").get(0).contains("已定义")
                        && lines(ctx, "/c del w").get(0).contains("删除"));
        show("参数个数", lines(ctx, "/c tri 1 2").get(1).contains("需要 1 个参数"));

        show("listcustom 前缀", lines(ctx, "/c listcustom").get(0).startsWith("§e自定义函数 2 个"));
        show("del", lines(ctx, "/c del a").get(0).contains("已删除"));
        show("del 不存在", lines(ctx, "/c del a").get(0).contains("没有函数"));

        show("listnative 函数数", lines(ctx, "/c listnative").get(0).equals("§e自带函数 63 个"));
        show("listnative 分类", lines(ctx, "/c listnative").get(2).contains("asin"));
        show(
                "@a 广播算式",
                "1+2 = 3".equals(joined(Commands.handle("/c 1+2 @a", ctx).broadcast).trim()));
        show("@a 广播 factor", Commands.handle("/c factor 360 @a", ctx).broadcast != null);
        show("@a 多行逐行发", Commands.handle("/c signal 10 27 @a", ctx).broadcast.size() == 2);
        show("@a 多行内容", joined(Commands.handle("/c signal 10 27 @a", ctx).broadcast).contains("~"));
        show(
                "@a 拒绝 def",
                String.join("", Commands.handle("/c def zz(x) x @a", ctx).lines)
                        .contains("不能发到聊天"));
        show("@a 只写标记", lines(ctx, "/c @a").get(0).contains("前面要写算式"));
        show("无 @a 不广播", Commands.handle("/c 1+2", ctx).broadcast == null);
        show("sq", ctx.engine().evaluate("sq(3)").primary().equals("9"));
        show("cb", ctx.engine().evaluate("cb(3)").primary().equals("27"));
        show("pow", ctx.engine().evaluate("pow(2,10)").primary().equals("1024"));
        show("lg", ctx.engine().evaluate("lg(1000)").primary().equals("3"));
        show("help 目录", lines(ctx, "/c help").get(2).contains("快速上手"));
        show("help 含 listcustom", joined(lines(ctx, "/c help 6")).contains("listcustom"));

        show(
                "错误先回显原式",
                lines(ctx, "/c 1/0").get(0).equals("§f1/0")
                        && lines(ctx, "/c 1/0").get(1).contains("除以零"));

        ctx.world =
                new Shortcuts.World() {
                    public double x() {
                        return 100.5;
                    }

                    public double y() {
                        return 64;
                    }

                    public double z() {
                        return -101.5;
                    }

                    public double yaw() {
                        return 90;
                    }

                    public double pitch() {
                        return 30;
                    }

                    public Shortcuts.Hit raycast() {
                        return new Shortcuts.Hit(false, 10, 64, -5);
                    }
                };
        show("快捷命令 ~~", lines(ctx, "/c ~~").get(0).equals("§f100 -102"));
        show("快捷命令 ~~~", lines(ctx, "/c ~~~").get(0).equals("§f100 64 -102"));
        show("快捷命令 @@", lines(ctx, "/c @@").get(0).equals("§f10 -5"));
        show("快捷命令 @@@", lines(ctx, "/c @@@").get(0).equals("§f10 64 -5"));
        show("/c 带位数按表达式", lines(ctx, "/c ~~2").get(0).equals("§f~~2"));
        show("/c 带星号按表达式", lines(ctx, "/c ~~*").get(0).equals("§f~~*"));
        ctx.world = null;
        show("快捷命令无世界", lines(ctx, "/c ~~").get(0).contains("只能在游戏里"));

        List<String> sig = lines(ctx, "/c signal 14");
        show("signal 标题", sig.get(0).equals("§e信号 14 §7（每格 64）"));
        show("signal 列全部预设", sig.size() == 7);
        show("signal 陶罐", sig.get(1).contains("60~63"));
        show("signal 大箱子", sig.get(6).contains("3210~3455"));
        show("signal 15 单值", lines(ctx, "/c signal 15").get(2).endsWith("§f192 §7（3组）"));
        show("signal 16 溢出", lines(ctx, "/c signal 16").get(0).contains("超过 15"));
        show("signal 负数", lines(ctx, "/c signal -1").get(0).contains("不能为负"));
        show("signal 指定槽位", lines(ctx, "/c signal 13 27").get(1).contains("1482~1604"));
        show("signal 指定堆叠", lines(ctx, "/c signallist 27 1").get(0).contains("27 格 · 每格 1"));
        show("signallist 1 级", lines(ctx, "/c signallist 27").get(2).contains("§f1 §7个"));
        show("signallist 15 级", lines(ctx, "/c signallist 27").get(16).contains("1728"));
        show("item 2 盒", lines(ctx, "/c item 3456").get(1).equals("§e= §f2盒"));
        show("item 分组", lines(ctx, "/c item 100 16").get(1).equals("§e= §f6组4个"));
        show("item 最小单位", lines(ctx, "/c item 1").get(1).equals("§e= §f1个"));
        show("stack 丢零头", lines(ctx, "/c stack 100").get(1).equals("§e= §f1组"));
        show("item 负数", lines(ctx, "/c item -1").get(1).contains("不能为负"));
        show("item 小数", lines(ctx, "/c item 1.5").get(1).contains("要是整数"));
        show("item 堆叠越界", lines(ctx, "/c item 1 100").get(1).contains("1–99"));
        show("factor 360", lines(ctx, "/c factor 360").get(0).equals("§e360 = §f2^3 * 3^2 * 5"));
        show("factor 质数", lines(ctx, "/c factor 97").get(0).contains("97 是质数"));
        show("factor 合数", lines(ctx, "/c factor 91").get(0).equals("§e91 = §f7 * 13"));
        show("factor 表达式", lines(ctx, "/c factor 10^2+27").get(0).contains("127 是质数"));
        show("factor 越界", lines(ctx, "/c factor 1").get(0).contains("只支持 2 ~"));
        show("factor 非整数", lines(ctx, "/c factor 1.5").get(0).equals("§cfactor 只接受整数"));

        show("config 列印", lines(ctx, "/c config").get(1).equals("§7decimal_digits §f12"));
        show("config 改位数", lines(ctx, "/c config decimal_digits 3").get(0).contains("已设置"));
        show("改位数后生效", ctx.engine().evaluate("1/3").primary().startsWith("0.333"));
        show("config 改角度", lines(ctx, "/c config angle_mode rad").get(0).contains("已设置"));
        show("角度生效", ctx.engine().evaluate("sin(pi/2)").primary().equals("1"));
        show("config 未知项", lines(ctx, "/c config foo 1").get(0).contains("未知配置项"));
        show("config 单说明", lines(ctx, "/c config decimal_digits").get(0).contains("默认 §f12"));
        show("config 阈值说明", lines(ctx, "/c config exact_digits").get(0).contains("10^n"));
        show(
                "只敲函数名",
                lines(ctx, "/c sqrt").get(0).startsWith("§e")
                        && lines(ctx, "/c sqrt").get(0).contains("平方根"));
        show("函数参数错给用法", lines(ctx, "/c sin(1,2)").get(1).contains("实际给了 2 个"));
        lines(ctx, "/c def f2(x) x+1");
        show("数字名可用", ctx.engine().evaluate("f2(3)").decimal.equals("4"));
        show("数字名定义无警告", lines(ctx, "/c def g2(x) x*2").get(0).contains("已定义"));
        show("概率内置", String.join("\n", lines(ctx, "/c normcdf 1.96")).contains("0.975"));
        show("概率帮助", lines(ctx, "/c normcdf").get(0).contains("正态分布函数"));
        show("概率缺参", lines(ctx, "/c betacdf 0.5").get(1).contains("需要 3 个参数"));
        show("factor 越界红字", lines(ctx, "/c factor 0").get(0).startsWith("§c"));
        show("factor 2^63 红字", lines(ctx, "/c factor 2^63").get(0).startsWith("§c"));
        show(
                "factor 长整型",
                lines(ctx, "/c factor 9223372036854775807")
                        .get(0)
                        .contains("9223372036854775807 ="));
        show("factor 大质数", lines(ctx, "/c factor 9223372036854775783").get(0).contains("是质数"));
        show("复制原式", Commands.handle("/c 1+2", ctx).copies.get(0).contains("1+2"));
        show("复制结果", Commands.handle("/c 1+2", ctx).copies.get(1).contains("3"));
        show(
                "复制分解式",
                Commands.handle("/c factor 360", ctx).copies.get(0).contains("2^3 * 3^2 * 5"));
        show("复制信号上下界", Commands.handle("/c signal 3 9", ctx).copies.get(1).size() == 2);
        StringBuilder many = new StringBuilder();
        for (int i = 1; i <= 127; i++) {
            if (i > 1) {
                many.append(',');
            }
            many.append('p').append(i);
        }
        show("def 127 参数", lines(ctx, "/c def big(" + many + ") 1").get(0).contains("127"));
        StringBuilder callArgs = new StringBuilder("/c big");
        for (int i = 1; i <= 127; i++) {
            callArgs.append(' ').append(i);
        }
        show("调用 127 参数", lines(ctx, callArgs.toString()).get(1).equals("§e= §f1"));

        // 重启：从文件重新读回来
        UserFunctions reloaded = new UserFunctions();
        Config again = Config.load(file, reloaded, log::add);
        show(
                "函数落盘",
                reloaded.has("tri")
                        && reloaded.get("tri", 1) != null
                        && reloaded.get("tri", 1).params.length == 1);
        show("位数落盘", again.decimalDigits == 3);
        show("角度落盘", again.angleMode.equals("rad"));
        show("reload 命令", lines(ctx, "/c reload").get(0).contains("已重新读取配置"));

        // 旧 chatcalc.json 自动迁移
        Path legacyDir = Files.createTempDirectory("calctool-legacy");
        Path legacy = legacyDir.resolve("chatcalc.json");
        Files.write(
                legacy,
                "{ \"decimal_digits\": 5, \"user_functions\": { \"leg\": { \"params\": [\"x\"], \"body\": \"x+1\" } } }"
                        .getBytes(StandardCharsets.UTF_8));
        UserFunctions migrated = new UserFunctions();
        Config legacyConfig = Config.load(legacyDir.resolve(Config.BASE_FILE), migrated, log::add);
        show("迁移位数", legacyConfig.decimalDigits == 5);
        show("迁移函数", migrated.has("leg"));
        show(
                "迁移写新文件",
                Files.isRegularFile(legacyDir.resolve(Config.BASE_FILE))
                        && Files.isRegularFile(
                                Config.functionsPath(legacyDir.resolve(Config.BASE_FILE))));

        // 坏配置回退
        Files.write(file, "{ 这不是 json".getBytes(StandardCharsets.UTF_8));
        Config recovered = Config.load(file, new UserFunctions(), log::add);
        show("坏配置回退默认", recovered.decimalDigits == 12);
        show(
                "坏配置被覆盖",
                new String(Files.readAllBytes(file), StandardCharsets.UTF_8)
                        .contains("decimal_digits"));

        System.out.println();
        System.out.println("通过 " + passed + " / " + (passed + failed));
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static List<String> lines(Commands.Context ctx, String message) {
        Commands.Reply reply = Commands.handle(message, ctx);
        if (!reply.handled) {
            throw new IllegalStateException("未接管：" + message);
        }
        return reply.lines;
    }

    private static String errorOf(Commands.Context ctx, String expr) {
        try {
            ctx.engine().evaluate(expr);
            return "";
        } catch (RuntimeException e) {
            return e.getMessage() == null ? "" : e.getMessage();
        }
    }

    private static String joined(List<String> lines) {
        StringBuilder sb = new StringBuilder();
        for (String line : lines) {
            sb.append(line).append('\n');
        }
        return sb.toString();
    }

    private static void show(String name, boolean ok) {
        if (ok) {
            passed++;
        } else {
            failed++;
            System.out.println("  FAIL " + name);
        }
    }
}
