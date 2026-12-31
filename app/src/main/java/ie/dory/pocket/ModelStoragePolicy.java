package ie.dory.pocket;

import java.util.*;

/** Only eligible cached weights can be suggested. No automatic deletion. */
final class ModelStoragePolicy {
    static final class Candidate {
        final int index; final long bytes,loads,lastLoaded;
        Candidate(int index,long bytes,long loads,long lastLoaded){this.index=index;this.bytes=bytes;this.loads=loads;this.lastLoaded=lastLoaded;}
    }
    static List<Candidate> ranked(Collection<Candidate> candidates){
        ArrayList<Candidate> sorted=new ArrayList<>(candidates);
        sorted.sort(Comparator.comparingLong((Candidate c)->c.loads).thenComparingLong(c->c.lastLoaded)
            .thenComparing(Comparator.comparingLong((Candidate c)->c.bytes).reversed()).thenComparingInt(c->c.index));
        return sorted;
    }
    static boolean[] recommend(List<Candidate> ordered,long missingBytes){
        boolean[] selected=new boolean[ordered.size()];
        for(int i=0;i<ordered.size()&&missingBytes>0;i++){selected[i]=true;missingBytes-=ordered.get(i).bytes;}
        return selected;
    }
    static long downloadSpace(long bytes){return 2*bytes+256L*1024*1024;}
}
