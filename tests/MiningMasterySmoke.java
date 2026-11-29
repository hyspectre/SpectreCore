import dev.hydev.spectrecore.mining.MiningMasteryRules;
public class MiningMasterySmoke {
    public static void main(String[] args) {
        assert MiningMasteryRules.chance(5,100)==10;
        assert MiningMasteryRules.chance(90,100)==100;
        assert MiningMasteryRules.chance(1,0)==1;
        int remainder=0,total=0;
        for(int i=0;i<5;i++){
            long value=MiningMasteryRules.charge(1,20,remainder);
            total+=value/100;remainder=(int)(value%100);
        }
        assert total==6 && remainder==0;
        assert MiningMasteryRules.charge(4,100,0)==800;
        System.out.println("PASS MiningMasterySmoke");
    }
}
