package ie.dory.pocket;

/** Shared offline dictation composition. Partial callbacks replace only the speech suffix. */
final class DictationDraft {
    private DictationDraft(){}
    static String merge(String original,String spoken){
        if(spoken==null||spoken.trim().isEmpty())return original;
        return original.isEmpty()?spoken:original+ (Character.isWhitespace(original.charAt(original.length()-1))?"":" ")+spoken;
    }
}
