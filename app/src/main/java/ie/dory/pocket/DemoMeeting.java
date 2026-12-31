package ie.dory.pocket;

/** Fictional input only; actual summaries and retrieval are generated on the device. */
final class DemoMeeting {
    static final String TRANSCRIPT = """
        FICTIONAL DEMO MEETING — none of these people, agreements or project facts are real.
        Maeve: Let's confirm Project Lantern, our community coffee kiosk. We have a €4,800 launch budget, not the €6,000 originally proposed. The pilot opens on 15 February 2027 at Harbour Hall. We agreed to use a borrowed espresso machine, not buy a new one.
        Omar: I own supplier selection. I'll obtain three bean quotes by 8 January 2027. Our preferred supplier is fictional Northstar Roasters, subject to the tasting and price.
        Claire: I'll organise volunteer training on 22 January 2027. We need six trained volunteers before launch. The backup venue is Birch Library; we only use it if Harbour Hall fails the accessibility inspection.
        Maeve: Decision: free coffee on opening morning; normal price €2.50 thereafter. The loyalty card idea is postponed until after the pilot. I will check the accessibility inspection booking by 12 January 2027.
        Omar: The key risk is delivery delay. If Northstar cannot meet the date, I will get a quote from the backup supplier, fictional Ember Beans.
        Claire: Open question: can we accept card payments offline? I will investigate, but we have not agreed a deadline. At our 29 January 2027 review we will check the quotes, venue, training and accessibility.
        Maeve: Confirmed. The spelling Maevẹ appeared on the earlier volunteer list; please check if that is me or another volunteer. The launch date remains 15 February 2027, budget €4,800, borrowed machine. No purchase of a new espresso machine has been approved.
        """;
    static final String SUPPLIER_REVIEW = """
        FICTIONAL DEMO MEETING — all names and events are invented. 8 January 2027, Project Lantern.
        Maeve: Omar works with Northstar Roasters on the bean quotes. Northstar quoted €320 but cannot guarantee delivery until 20 February. Ember Beans quoted €360 and can deliver 10 February.
        Omar: I recommend Ember Beans, but the tasting is on 12 January. Supplier selection is not final.
        Claire: Harbour Hall passed the accessibility inspection. Birch Library remains the fallback. Six volunteers are registered but only four confirmed training.
        Maevẹ: I appear on the volunteer list. Please confirm whether I am the same Maeve who chairs these reviews.
        """;
    static final String PILOT_REVIEW = """
        FICTIONAL DEMO MEETING — all names and events are invented. 29 January 2027, Project Lantern.
        Maeve: We selected Ember Beans after the tasting. The original Northstar preference is superseded. Omar manages supplier delivery.
        Claire: Training finished on 22 January; six volunteers attended. Harbour Hall is confirmed. The pilot opening has moved from 15 February to 17 February because of a venue booking conflict.
        Omar: The budget is still €4,800. Do not treat the original €6,000 proposal as approved. Ember Beans will deliver on 10 February.
        Maeve: Offline payment testing is still open; Claire will report by 5 February.
        """;
    private DemoMeeting(){}
}
