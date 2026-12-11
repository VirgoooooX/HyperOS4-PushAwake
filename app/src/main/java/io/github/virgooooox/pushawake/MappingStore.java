package io.github.virgooooox.pushawake;
import android.content.SharedPreferences;
final class MappingStore {
    static final String PREFS="gms_mapping", KEY="verified_mapping", TEST_DYNAMIC="test_dynamic", MCS_KEY="verified_mcs_mapping";
    private MappingStore(){}
    private static String key(String base,long version){return base+"_"+version;}
    static boolean isMappingKey(String k){return KEY.equals(k)||MCS_KEY.equals(k)||k.startsWith(KEY+"_")||k.startsWith(MCS_KEY+"_");}
    static GmsMapping load(SharedPreferences p,long version){
        try{
            if(p==null)return null;
            GmsMapping m=GmsMapping.decode(p.getString(key(KEY,version),null));
            if(m!=null&&m.version==version)return m;
            m=load(p);return m!=null&&m.version==version?m:null;
        }catch(Throwable t){return null;}
    }
    static McsMapping loadMcs(SharedPreferences p,long version){
        try{
            if(p==null)return null;
            McsMapping m=McsMapping.decode(p.getString(key(MCS_KEY,version),null));
            if(m!=null&&m.version()==version)return m;
            m=loadMcs(p);return m!=null&&m.version()==version?m:null;
        }catch(Throwable t){return null;}
    }
    static GmsMapping load(SharedPreferences p){
        try{return p==null?null:GmsMapping.decode(p.getString(KEY,null));}catch(Throwable t){return null;}
    }
    static boolean save(SharedPreferences p,GmsMapping m){
        try{return p!=null&&m!=null&&m.validDynamic()&&p.edit().putString(KEY,m.encode()).putString(key(KEY,m.version),m.encode()).commit();}catch(Throwable t){return false;}
    }
    static McsMapping loadMcs(SharedPreferences p){
        try{return p==null?null:McsMapping.decode(p.getString(MCS_KEY,null));}catch(Throwable t){return null;}
    }
    static boolean saveMcs(SharedPreferences p,McsMapping m){
        try{return p!=null&&m!=null&&m.validDynamic()&&p.edit().putString(MCS_KEY,m.encode()).putString(key(MCS_KEY,m.version()),m.encode()).commit();}catch(Throwable t){return false;}
    }
}
