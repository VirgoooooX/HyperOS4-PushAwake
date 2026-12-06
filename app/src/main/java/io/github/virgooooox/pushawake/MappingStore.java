package io.github.virgooooox.pushawake;
import android.content.SharedPreferences;
final class MappingStore {
    static final String PREFS="gms_mapping", KEY="verified_mapping", TEST_DYNAMIC="test_dynamic", MCS_KEY="verified_mcs_mapping";
    private MappingStore(){}
    static GmsMapping load(SharedPreferences p){
        try{return p==null?null:GmsMapping.decode(p.getString(KEY,null));}catch(Throwable t){return null;}
    }
    static boolean save(SharedPreferences p,GmsMapping m){
        try{return p!=null&&m!=null&&m.validDynamic()&&p.edit().putString(KEY,m.encode()).commit();}catch(Throwable t){return false;}
    }
    static McsMapping loadMcs(SharedPreferences p){
        try{return p==null?null:McsMapping.decode(p.getString(MCS_KEY,null));}catch(Throwable t){return null;}
    }
    static boolean saveMcs(SharedPreferences p,McsMapping m){
        try{return p!=null&&m!=null&&m.validDynamic()&&p.edit().putString(MCS_KEY,m.encode()).commit();}catch(Throwable t){return false;}
    }
}
