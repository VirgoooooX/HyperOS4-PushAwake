package io.github.virgooooox.pushawake;

import java.util.Arrays;

/** Private APK fixture regression. No GMS package is committed. */
public final class UpdatedGmsMappingTest {
    public static void main(String[] args)throws Exception{
        if(args.length==0)throw new IllegalArgumentException("Provide the updated base APK and its splits");
        String[] splits=Arrays.copyOfRange(args,1,args.length);
        MappingTest.test(args[0],splits,264832035L,"Lcrnr;->o(Lijol;)Z","crnr","ijol","crit");
        McsMappingTest.verify(args[0],splits,264832035L,"Lcrpo;->A(Lcrqm;Ljrxs;)Lguad;",McsMapping.DEC_2026,"crpo","jrwb","J","z");
        System.out.println("Updated GMS queue and MCS fixture checks passed");
    }
}
