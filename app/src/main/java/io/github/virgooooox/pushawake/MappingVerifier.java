package io.github.virgooooox.pushawake;

import io.github.virgooooox.pushawake.scan.QueueTemplate;
import java.util.List;

/** Bind roles only after an audited full or role-based proof. */
final class MappingVerifier {
    private static String javaType(String d){
        if(!d.startsWith("L")||!d.endsWith(";"))throw new IllegalArgumentException("type");
        String n=d.substring(1,d.length()-1).replace('/','.');
        if(!GmsMapping.name(n))throw new IllegalArgumentException("name");return n;
    }
    private static String field(QueueTemplate.Evidence e,int i,String type){
        String d=e.fields().get(i), prefix=e.message()+"->";
        if(!d.startsWith(prefix)||!d.endsWith(":"+type))throw new IllegalStateException("field role mismatch");
        return d.substring(prefix.length(),d.length()-type.length()-1);
    }
    static GmsMapping verify(long version,GmsIdentity.Snapshot id,QueueTemplate.Evidence e){
        try{
            String template=e.digest();var rule=GmsMapping.profile(template);
            if(rule==null){template=e.normalizedDigest();rule=GmsMapping.profile(template);}
            if(GmsMapping.ROLES.equals(template))return null; // never accept the role digest as a whole-method hash
            if(rule==null && e.roles()!=null && GmsMapping.ROLES.equals(e.roles().digest())) {
                var roles=e.roles();
                if(roles.fields().size()!=4 || !e.fields().containsAll(roles.fields())
                    || !e.methods().contains(roles.dispatch()))return null;
                template=roles.digest(); rule=GmsMapping.profile(template);
                e=new QueueTemplate.Evidence(e.digest(),e.queue(),e.message(),roles.fields(),
                    List.of(roles.dispatch()),e.callers(),e.ttlMask(),e.presenceRef(),e.ttlRef());
            }
            if(rule==null||e.callers()!=rule.callers()||e.ttlMask()!=rule.ttlMask()
                ||!e.presenceRef().equals(e.fields().get(rule.presenceRole()))||!e.ttlRef().equals(e.fields().get(rule.ttlRole())))return null;
            // Exact template comparison also includes the mask/literal, registers,
            // field accesses, caller return branches, dispatch and proto field table.
            String q=e.queue();int arrow=q.indexOf("->"),open=q.indexOf('(');
            String queueClass=javaType(q.substring(0,arrow)), queueMethod=q.substring(arrow+2,open);
            if(!q.substring(open).equals("("+e.message()+")Z"))return null;
            String dispatch=e.methods().get(rule.dispatchRole());
            int a=dispatch.indexOf("->"),b=dispatch.indexOf('('),c=dispatch.indexOf(')');
            String dc=javaType(dispatch.substring(0,a)), dm=dispatch.substring(a+2,b);
            String prefix=e.message()+"Z";
            String args=dispatch.substring(b+1,c);
            if(!args.startsWith(prefix))return null;
            String tail=args.substring(prefix.length());int sep=tail.indexOf(';');
            if(sep<1||!tail.endsWith(";")||tail.indexOf(';',sep+1)!=tail.length()-1)return null;
            String wake=javaType(tail.substring(0,sep+1)),extra=javaType(tail.substring(sep+1));
            GmsMapping m=new GmsMapping(version,id.baseHash(),id.codeFingerprint(),id.installStamp(),template,
                queueClass,queueMethod,javaType(e.message()),field(e,rule.targetRole(),"Ljava/lang/String;"),field(e,rule.priorityRole(),"I"),
                field(e,rule.ttlRole(),"I"),field(e,rule.presenceRole(),"I"),e.ttlMask(),rule.normal(),rule.high(),rule.reduced(),dc,dm,wake,extra);
            return m.validDynamic()?m:null;
        }catch(Throwable t){return null;}
    }
}
