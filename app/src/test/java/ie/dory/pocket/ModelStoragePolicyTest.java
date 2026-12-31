package ie.dory.pocket;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
public class ModelStoragePolicyTest {
    @Test public void prioritizesLeastLoadedThenOldest(){
        List<ModelStoragePolicy.Candidate> got=ModelStoragePolicy.ranked(Arrays.asList(
            new ModelStoragePolicy.Candidate(0,400,9,10),
            new ModelStoragePolicy.Candidate(1,300,1,100),
            new ModelStoragePolicy.Candidate(2,200,1,20)));
        assertEquals(2,got.get(0).index);assertEquals(1,got.get(1).index);assertEquals(0,got.get(2).index);
        assertArrayEquals(new boolean[]{true,true,false},ModelStoragePolicy.recommend(got,400));
        assertArrayEquals(new boolean[]{false,false,false},ModelStoragePolicy.recommend(got,0));
    }
    @Test public void recommendsAllWhenInsufficientSpace(){
        List<ModelStoragePolicy.Candidate> got=ModelStoragePolicy.ranked(Arrays.asList(new ModelStoragePolicy.Candidate(1,100,2,4)));
        assertArrayEquals(new boolean[]{true},ModelStoragePolicy.recommend(got,200));
        assertEquals(2*4094252352L+256L*1024*1024,ModelStoragePolicy.downloadSpace(4094252352L));
    }
}
