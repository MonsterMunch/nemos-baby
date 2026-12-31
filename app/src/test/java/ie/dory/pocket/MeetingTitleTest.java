package ie.dory.pocket;
import org.junit.Test;
import static org.junit.Assert.*;
public class MeetingTitleTest {
 @Test public void removesFormattingAndKeepsTitle(){
  assertEquals("Recruitment interview with Rigby",MeetingTitle.clean("Title: **Recruitment interview with Rigby**\nExplanation"));
  assertTrue(MeetingTitle.generic("Meeting · 30 Dec 17:53"));
  assertFalse(MeetingTitle.generic("Recruitment interview with Rigby"));
 }
 @Test public void handlesFallbackAndLongText(){
  assertEquals("Untitled meeting",MeetingTitle.fallback(""));
  assertEquals("First topic of conversation",MeetingTitle.fallback("First topic\nof conversation"));
  assertTrue(MeetingTitle.clean("a".repeat(200)).length()<=96);
 }
}
