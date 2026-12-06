import io.github.virgooooox.pushawake.scan.QueueTemplate;
public class TemplateAudit {
    public static void main(String[] args)throws Exception {
        var e=QueueTemplate.inspect(args[0],null,args[1]);
        System.out.println("DIGEST "+e.digest()+" callers="+e.callers());
        System.out.println("NORMALIZED "+e.normalizedDigest());
        for(int i=0;i<e.fields().size();i++){
            String f=e.fields().get(i);if(f.startsWith(e.message()+"->"))System.out.println("FIELD "+i+" "+f);
        }
        for(int i=0;i<e.methods().size();i++){
            String m=e.methods().get(i);if(m.contains("("+e.message()+"Z"))System.out.println("METHOD "+i+" "+m);
        }
    }
}
