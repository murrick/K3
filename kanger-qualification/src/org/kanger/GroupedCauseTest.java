package org.kanger;

import org.junit.jupiter.api.Test;

class GroupedCauseTest {
    @Test
    void nativeCauseGroupsSurviveInferenceTransactionsAndReopen() throws Exception {
        GroupedCauseRunner.main(new String[0]);
    }
}
