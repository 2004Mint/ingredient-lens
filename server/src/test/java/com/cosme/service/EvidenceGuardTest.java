package com.cosme.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 证据问答的引用/用语护栏。 */
class EvidenceGuardTest {

    private static final String OK =
            "烟酰胺排在配方后段，属于位次上的概念添加[1]。它在这瓶里更可能是辅助角色[2]。";

    @Test
    void citationsWithinRangePass() {
        assertNull(ExplainService.guardEvidence(OK, 3));
    }

    @Test
    void atLeastOneCitationIsRequired() {
        assertNotNull(ExplainService.guardEvidence("烟酰胺排在配方后段，属于位次上的概念添加，不是主要功效来源。", 3));
    }

    @Test
    void citationOutOfRangeIsRejected() {
        assertNotNull(ExplainService.guardEvidence(OK.replace("[2]", "[4]"), 3));
        assertNotNull(ExplainService.guardEvidence(OK.replace("[2]", "[0]"), 3));
    }

    @Test
    void multipleCitationsInOneMarkerAreSupported() {
        assertNull(ExplainService.guardEvidence(OK.replace("[2]", "[1,2]"), 3));
        assertNotNull(ExplainService.guardEvidence(OK.replace("[2]", "[1,9]"), 3));
    }

    @Test
    void numbersAndMedicalWordsStillBlockedAfterStrippingCitations() {
        assertNotNull(ExplainService.guardEvidence("烟酰胺排在第 12 位，浓度大概 5%，所以只是概念添加[1]。", 3));
        assertNotNull(ExplainService.guardEvidence("这个成分可以治疗痤疮，建议按处方使用，效果很好[1]。", 3));
    }

    @Test
    void endingWithCitationCountsAsFinishedSentence() {
        assertTrue(ExplainService.endsWithCitationOrTerminal("这就是结论。[1]"));
        assertFalse(ExplainService.endsWithCitationOrTerminal("这句话还没说完[1]"));
        assertFalse(ExplainService.endsWithCitationOrTerminal(""));
    }
}
