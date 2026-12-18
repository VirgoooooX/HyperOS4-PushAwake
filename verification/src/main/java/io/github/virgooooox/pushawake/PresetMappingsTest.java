package io.github.virgooooox.pushawake;
public final class PresetMappingsTest {
    public static void main(String[] args){
        String[][] fixtures={
            {"264934035","99be8242b38170333ca2d78067f4d434e3e6ccd880496e96f02da46e4864a046","94150fa1c760d9a70167eb5699fc1f479f536847372a83f7ec1f7859b68bea00"},
            {"263032035","05de4f30a39a0db182f50bca1adf82ed2a8c05c09463e1ccddbe9ae95b9301e3","76bc1424d4fa6a32da2401b324078366fe2ea6248971ff7b09764ed2de417280"},
            {"264531035","bd596149da4178510fdb00abf417747300e45e73b08433dadbd6e14b329ba6f2","2547db080160699a5c13d0f595542bfa0f95c83045f110a1c8bed43f02cbae84"},
            {"264832035","fc539e9d3a89675f3bcc86710be612671a76ed2471ce2cf46f38d5fdf2585f33","c9a99df71d5fdd7fd402e520f42644224a16ec24b9b147e99dcc0b52b2f7ef53"}
        };
        for(String[] f:fixtures){
            long v=Long.parseLong(f[0]);var id=new GmsIdentity.Snapshot(f[1],f[2],"1".repeat(64));
            var q=GmsMapping.audited(v,id);var m=McsMapping.audited(v,id);
            if(!PresetMappings.supportsVersion(v)||q==null||m==null||!q.sameIdentity(v,id)||!m.sameIdentity(v,id))throw new AssertionError("preset "+v);
            var wrong=new GmsIdentity.Snapshot(f[1],"0".repeat(64),id.installStamp());
            if(GmsMapping.audited(v,wrong)!=null||McsMapping.audited(v,wrong)!=null||GmsMapping.audited(v+1,id)!=null||McsMapping.audited(v+1,id)!=null)throw new AssertionError("identity guard "+v);
            System.out.println("PASS Queue and MCS preset "+v);
        }
    }
}
