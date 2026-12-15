import net.minecraftforge.srgutils.*;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.*;
import org.objectweb.asm.tree.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import java.io.*;

/** Build-time only. Compile against Mojang names, translate references to the target loader's production namespace. */
public class Names extends Remapper {
    final IMappingFile names;
    IMappingFile original, runtime;
    final Map<String,List<String>> parents = new HashMap<>();
    final Map<String,String> mixins = new HashMap<>();
    Names(IMappingFile names) { this.names = names; }
    static IMappingFile load(String file, String entry) throws Exception {
        try (ZipFile zip = new ZipFile(file)) {
            return IMappingFile.load(zip.getInputStream(zip.getEntry(entry)));
        }
    }
    public String map(String owner) { return names.remapClass(owner); }
    String resolve(String owner, String name, String desc) {
        owner = mixins.getOrDefault(owner,owner);
        if (original == null) {
            var c=names.getClass(owner);
            if(c==null) return name;
            return desc==null ? c.remapField(name) : c.remapMethod(name,desc);
        }
        var cls = original.getClass(owner);
        if (cls != null) {
            var member = desc==null ? cls.getField(name) : cls.getMethod(name,desc);
            if (member!=null) {
                String mapped = inherited(owner,member.getMapped(),desc==null?null:original.remapDescriptor(desc));
                if(mapped!=null) return mapped;
                return member.getMapped();
            }
        }
        for(String parent : parents.getOrDefault(owner,List.of())) {
            String n=resolve(parent,name,desc);
            if(!n.equals(name)) return n;
        }
        return name;
    }
    // Intermediary stores virtual methods only on their declaring base/interface.
    String inherited(String owner,String obf,String desc){
        var cls=runtime.getClass(original.remapClass(owner));
        if(cls!=null) {
            var m=desc==null ? cls.getField(obf) : cls.getMethod(obf,desc);
            if(m!=null) return m.getMapped();
        }
        if(desc!=null) for(String parent:parents.getOrDefault(owner,List.of())){
            String n=inherited(parent,obf,desc);
            if(n!=null)return n;
        }
        return null;
    }
    public String mapFieldName(String owner,String name,String desc) {return resolve(owner,name,null);}
    public String mapMethodName(String owner,String name,String desc) {return resolve(owner,name,desc);}
    void index(ZipFile zip) throws IOException {
        for(var e:Collections.list(zip.entries())) if(e.getName().endsWith(".class")){
            var cr=new ClassReader(zip.getInputStream(e));
            var list=new ArrayList<>(Arrays.asList(cr.getInterfaces()));
            if(cr.getSuperName()!=null) list.add(cr.getSuperName());
            parents.put(cr.getClassName(),list);
        }
    }
    void compileJar(String version,String suffix) throws Exception {
        try(var zip=new ZipFile(version+".jar");var out=new ZipOutputStream(Files.newOutputStream(Path.of(version+suffix+".jar")))){
            out.setLevel(1);
            for(var e:Collections.list(zip.entries())) if(e.getName().endsWith(".class")){
                var cr=new ClassReader(zip.getInputStream(e));
                var cw=new ClassWriter(0);
                cr.accept(new ClassRemapper(cw,this),ClassReader.SKIP_DEBUG|ClassReader.SKIP_CODE|ClassReader.SKIP_FRAMES);
                out.putNextEntry(new ZipEntry(map(cr.getClassName())+".class"));
                out.write(cw.toByteArray());
                out.closeEntry();
            }
        }
    }
    void rewrite(Path dir,String version) throws Exception {
        try(var z=new ZipFile(version+"-named.jar")){index(z);}
        for(Path file:Files.walk(dir).filter(p->p.toString().endsWith(".class")).toList()){
            var cn=new ClassNode();
            new ClassReader(Files.readAllBytes(file)).accept(cn,0);
            if(cn.invisibleAnnotations!=null) for(var ann:cn.invisibleAnnotations)
                if(ann.desc.endsWith("/Mixin;")){
                    String owner=((Type)((List<?>)ann.values.get(1)).get(0)).getInternalName();
                    mixins.put(cn.name,owner);
                    for(var method:cn.methods) if(method.visibleAnnotations!=null)
                        for(var a:method.visibleAnnotations) if(a.desc.endsWith("/Inject;")){
                            int i=a.values.indexOf("method")+1;
                            String key=(String)((List<?>)a.values.get(i)).get(0);
                            var candidates=names.getClass(owner).getMethods().stream().filter(m->m.getOriginal().equals(key)).toList();
                            if(candidates.size()!=1) throw new IllegalArgumentException(owner+"."+key+" "+candidates);
                            var m=candidates.get(0);
                            a.values.set(i,List.of(mapMethodName(owner,key,m.getDescriptor())+mapMethodDesc(m.getDescriptor())));
                        }
                }
            var cw=new ClassWriter(0);
            cn.accept(new ClassRemapper(cw,this));
            Files.write(file,cw.toByteArray());
        }
    }
    public static void main(String[] args) throws Exception {
        String v=args[0];
        var base=v.equals("1.12.2")?load("../proxy/mcp-1.12.2-srg.zip","joined.srg").reverse():IMappingFile.load(new File(v+".txt"));
        if(args.length==1){new Names(base.reverse()).compileJar(v,"-named");return;}
        if(args[1].equals("liteloader")){
            Names lite=new Names(base);
            lite.original=base;
            lite.runtime=base.reverse().chain(base);
            lite.rewrite(Path.of(args[2]),v);
            return;
        }
        boolean fabric=args[1].equals("fabric");
        var runtime=fabric?load(v+"-fabric.zip","mappings/mappings.tiny"):load(args[3],"config/joined.tsrg");
        if(!fabric && !v.equals("1.16.5")){
            var obf=base.reverse();
            runtime=runtime.rename(new IRenamer(){
                public String rename(IMappingFile.IClass c){return obf.remapClass(c.getOriginal());}
            });
        }
        if(!fabric && (!Files.exists(Path.of(v+"-srg.jar")) || Files.size(Path.of(v+"-srg.jar"))<1000)) new Names(runtime).compileJar(v,"-srg");
        Names converter=new Names(base.chain(runtime));
        converter.original=base;
        converter.runtime=runtime;
        converter.rewrite(Path.of(args[2]),v);
    }
}
