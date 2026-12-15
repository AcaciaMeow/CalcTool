using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Security.Cryptography;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;

static class CalcToolUpdater
{
    static string DefaultConfig() {
        // The project copy moves with the project. A standalone copy uses the shared config.
        var dir = new DirectoryInfo(AppDomain.CurrentDomain.BaseDirectory);
        if (dir.Parent != null && dir.Name.Equals("build", StringComparison.OrdinalIgnoreCase))
            return Path.Combine(dir.Parent.FullName, "deploy", "instances.txt");
        using (var stream = typeof(CalcToolUpdater).Assembly.GetManifestResourceStream("default-config")) {
            if (stream != null) {
                using (var reader = new StreamReader(stream, Encoding.UTF8))
                    return reader.ReadToEnd().Trim();
            }
        }
        return Path.Combine(dir.FullName, "deploy", "instances.txt");
    }
    const string VersionPattern = @"(?<ver>\d+\.\d+\.\d+)(?:-(?<stage>alpha|beta|rc)\.?(?<n>\d+))?";
    static readonly Regex Package = new Regex(@"^calctool-" + VersionPattern +
        @"-mc(?<mc>\d+(?:\.\d+){1,2})-(?<loader>fabric|forge|neoforge|liteloader)\.(?<ext>jar|litemod)$",RegexOptions.IgnoreCase);
    static readonly Regex Legacy = new Regex(@"^calc-tool-4\.\d+\.\d+\.jar$",RegexOptions.IgnoreCase);
    static readonly StringComparer IgnoreCase = StringComparer.OrdinalIgnoreCase;
    static readonly StringBuilder Log = new StringBuilder();
    static string source, backup, root, config = DefaultConfig();
    static bool dry, quiet;
    static int updated, same, failed;
    static void Say(string s) { Console.WriteLine(s); Log.AppendLine(s); }
    static string Resolve(string dir,string path) {
        if (String.IsNullOrWhiteSpace(path)) throw new Exception("配置中的路径为空");
        return Path.GetFullPath(Path.Combine(dir,path)).TrimEnd('\\','/');
    }
    static string Hash(string path) {
        using (var sha = SHA256.Create())
        using (var input = File.OpenRead(path))
            return BitConverter.ToString(sha.ComputeHash(input)).Replace("-","");
    }
    class Mod {
        public string Name, Sha, Loader, Mc;
        public Version Ver;
        public int Stage, Number;
    }
    class Target { public string Dir, Loader, Mc; }
    static List<Target> ReadConfig() {
        var lines = File.ReadAllLines(config,Encoding.UTF8).Select(s=>s.Trim())
            .Where(s=>s.Length>0 && !s.StartsWith("#")).ToList();
        var basePath=Path.GetDirectoryName(config);
        var settings = new Dictionary<string,string>(IgnoreCase);
        foreach (string s in lines.Where(x=>!x.Contains("|"))) {
            string[] pair=s.Split(new[]{'='},2);
            if(pair.Length!=2) throw new Exception("配置行格式错误 " + s);
            settings.Add(pair[0].Trim(),Resolve(basePath,pair[1].Trim()));
        }
        root=settings["root"];
        source=settings["source"];
        backup=Path.Combine(settings["backup"],DateTime.Now.ToString("yyyyMMdd-HHmmss-fff"));
        var targets = new List<Target>();
        foreach (string s in lines.Where(x=>x.Contains("|"))) {
            var a=s.Split('|').Select(x=>x.Trim()).ToArray();
            if(a.Length!=3 || !Regex.IsMatch(a[0],@"^\d+(\.\d+){1,2}$") ||
               !Regex.IsMatch(a[1],@"^(fabric|forge|neoforge|liteloader|dual)$",RegexOptions.IgnoreCase))
                throw new Exception("实例配置错误 " + s);
            var t=new Target { Mc=a[0], Loader=a[1].ToLowerInvariant(), Dir=Resolve(root,a[2]) };
            if(!IgnoreCase.Equals(Path.GetFileName(t.Dir),"mods") || IgnoreCase.Equals(source,t.Dir)
                || targets.Any(x=>IgnoreCase.Equals(t.Dir,x.Dir)) || backup.StartsWith(t.Dir+"\\",StringComparison.OrdinalIgnoreCase))
                throw new Exception("请检查重复目录、备份目录或 mods 路径 " + t.Dir);
            targets.Add(t);
        }
        if (targets.Count==0) throw new Exception("没有配置任何实例");
        return targets;
    }
    static List<Mod> Catalog() {
        var mods=new List<Mod>();
        foreach(string row in File.ReadAllLines(Path.Combine(source,"SHA256SUMS.txt"))) {
            Match line=Regex.Match(row,@"^([0-9A-Fa-f]{64})\s+(\S+)$");
            if(!line.Success) continue;
            string name=line.Groups[2].Value;
            Match m=Package.Match(name);
            if(!m.Success) continue;
            string loader=m.Groups["loader"].Value.ToLowerInvariant();
            if((loader=="liteloader")!=IgnoreCase.Equals(m.Groups["ext"].Value,"litemod")) continue;
            string stage=m.Groups["stage"].Value.ToLowerInvariant();
            mods.Add(new Mod{ Name=name, Sha=line.Groups[1].Value, Loader=loader, Mc=m.Groups["mc"].Value,
                Ver=Version.Parse(m.Groups["ver"].Value),
                Stage=Array.IndexOf(new[]{"alpha","beta","rc",""},stage),
                Number=stage==""?0:Int32.Parse(m.Groups["n"].Value) });
        }
        if(mods.Count==0) throw new Exception("没有找到有效的 CalcTool 构建清单");
        return mods;
    }
    static string EnabledName(string name) {
        return Regex.Replace(name,@"\.disabled$","",RegexOptions.IgnoreCase);
    }
    static void ProcessTarget(Target t,int index,List<Mod> catalog) {
        if(!Directory.Exists(t.Dir)) throw new DirectoryNotFoundException("找不到 " + t.Dir);
        var old=Directory.GetFiles(t.Dir).Select(Path.GetFileName)
            .Where(n=>Package.IsMatch(EnabledName(n)) || Legacy.IsMatch(EnabledName(n))).ToList();
        var next=new Dictionary<string,Mod>(IgnoreCase);
        bool dual=t.Loader=="dual";
        bool forgeOn=old.Any(n=>n.EndsWith("-forge.jar",StringComparison.OrdinalIgnoreCase));
        bool liteOn=old.Any(n=>n.EndsWith(".litemod",StringComparison.OrdinalIgnoreCase));
        string active=dual ? (forgeOn && !liteOn ? "forge":"liteloader") : t.Loader;
        foreach(string loader in dual ? new[]{"forge","liteloader"} : new[]{active}) {
            Mod mod=catalog.Where(x=>x.Mc==t.Mc && x.Loader==loader)
                .OrderByDescending(x=>x.Ver).ThenByDescending(x=>x.Stage).ThenByDescending(x=>x.Number).FirstOrDefault();
            if(mod==null) throw new Exception("清单缺少 " + t.Mc + " " + loader);
            string path=Path.Combine(source,mod.Name);
            if(!IgnoreCase.Equals(Hash(path),mod.Sha)) throw new Exception("源文件校验失败 " + mod.Name);
            next.Add(mod.Name+(active==loader ? "" : ".disabled"),mod);
        }
        string label=Path.GetFileName(Path.GetDirectoryName(t.Dir))+(dual?"（启用 "+active+"）":"");
        if(old.Count==next.Count && old.All(n=>next.ContainsKey(n) && IgnoreCase.Equals(Hash(Path.Combine(t.Dir,n)),next[n].Sha))) {
            Say("[已是最新] "+label); same++; return;
        }
        if(dry) {
            Say("[预览] "+label+"   "+String.Join(", ",old.ToArray())+" -> "+String.Join(", ",next.Keys.ToArray()));
        } else {
            Install(t,old,next,index);
            Say("[已更新] "+label+"   "+String.Join(", ",next.Keys.ToArray()));
        }
        updated++;
    }
    static void Install(Target t,List<string> old,Dictionary<string,Mod> next,int index) {
        string save=Path.Combine(backup,index.ToString("00")+"-"+Path.GetFileName(Path.GetDirectoryName(t.Dir)));
        var staged = new Dictionary<string,string>();
        var moved = new List<string>();
        var added = new List<string>();
        try {
            // Stage and verify everything before taking a working version out of mods.
            foreach(var pair in next) {
                string tmp=Path.Combine(t.Dir,".calctool-"+Guid.NewGuid().ToString("N")+".tmp");
                staged.Add(pair.Key,tmp);
                File.Copy(Path.Combine(source,pair.Value.Name),tmp,false);
                if(!IgnoreCase.Equals(Hash(tmp),pair.Value.Sha)) throw new IOException("临时文件校验失败");
            }
            if(old.Count>0) {
                Directory.CreateDirectory(save);
                File.WriteAllText(Path.Combine(save,"original-folder.txt"),t.Dir,Encoding.UTF8);
            }
            foreach(string name in old) {
                File.Move(Path.Combine(t.Dir,name),Path.Combine(save,name));
                moved.Add(name);
            }
            foreach(var pair in staged) {
                string dest=Path.Combine(t.Dir,pair.Key);
                File.Move(pair.Value,dest);
                added.Add(dest);
            }
        } catch {
            foreach(string path in added) {
                try { File.Delete(path); } catch(Exception ex) { Say("回滚失败 "+ex.Message); }
            }
            foreach(string name in moved) {
                try { File.Move(Path.Combine(save,name),Path.Combine(t.Dir,name)); }
                catch(Exception ex) { Say("需手动还原 "+Path.Combine(save,name)+"  "+ex.Message); }
            }
            throw;
        } finally {
            foreach(string path in staged.Values) {
                try { if(File.Exists(path)) File.Delete(path); } catch(Exception ex) { Say("临时文件清理失败 "+ex.Message); }
            }
        }
    }
    static int Main(string[] args) {
        try {
            for(int i=0;i<args.Length;i++) {
                if(args[i]=="--dry-run") dry=true;
                else if(args[i]=="--no-wait") quiet=true;
                else if(args[i]=="--config" && i+1<args.Length) config=Path.GetFullPath(args[++i]);
                else throw new Exception("未知参数 "+args[i]);
            }
            bool first;
            using(var mutex=new Mutex(true,@"Local\CalcToolMinecraftUpdater",out first)) {
                if(!first) throw new Exception("另一份更新工具正在运行");
                Say(dry ? "CalcTool 安装预览（不会写入）" : "CalcTool 一键更新    "+DateTime.Now);
                Say("配置  "+config);
                var targets=ReadConfig();
                var mods=Catalog();
                Say("来源  "+source+"\n");
                int index=0;
                foreach(var t in targets) {
                    try { ProcessTarget(t,++index,mods); }
                    catch(Exception ex) { failed++; Say("[失败] "+t.Dir+"  "+ex.Message); }
                }
                Say(String.Format("\n共 {0} 个实例    {1} {2}    已是最新 {3}    失败 {4}",
                    targets.Count,dry?"待更新":"已更新",updated,same,failed));
                if(!dry && Directory.Exists(backup)) Say("旧包备份  "+backup);
                if(!dry) File.WriteAllText(Path.Combine(Path.GetDirectoryName(config),"last-update.log"),Log.ToString(),Encoding.UTF8);
            }
        } catch(Exception ex) { failed++; Say("更新中止  "+ex.Message); }
        if(!quiet && !Console.IsInputRedirected) {
            if(failed>0) { Say("请关闭游戏并检查以上提示，按任意键退出。"); Console.ReadKey(true); }
            else { Say(dry?"预览完成。":"更新完成，可以从启动器开游戏了。"); Thread.Sleep(3500); }
        }
        return failed==0?0:1;
    }
}
