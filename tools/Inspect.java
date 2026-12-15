import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
class Inspect {
 public static void main(String[] a)throws Exception {
 for(String v:a[0].split(",")){
 try(var z=new ZipFile(v+(v.startsWith("1.")?"-named":"")+".jar")){
 System.out.print(v+" ");
 for(int i=1;i<a.length;i+=2){
 var e=z.getEntry("net/minecraft/"+a[i].replace('.','/')+".class");
 if(e==null){System.out.print("MISSING "+a[i]);continue;}
 var c=new ClassNode();
 new ClassReader(z.getInputStream(e)).accept(c,ClassReader.SKIP_CODE);
 for(var f:c.fields)if(f.name.matches(a[i+1]))System.out.print(f.name+":"+f.desc.replaceAll("L[\\w/]+/","")+" ");
 for(var m:c.methods)if(m.name.matches(a[i+1]))System.out.print(m.name+m.desc.replaceAll("L[\\w/]+/","")+" ");
 }
 System.out.println();
 }
 }
 }
}
