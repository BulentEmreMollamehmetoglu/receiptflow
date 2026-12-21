package com.receiptflow;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.MediaType;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.assertj.core.api.Assertions.assertThat;
@SpringBootTest
@AutoConfigureMockMvc
class ReceiptApiTest {
 @Autowired MockMvc mvc;
 @Autowired JdbcTemplate db;
 String text = "{\"merchant\":\"Rail Cafe\",\"amountCents\":1200,\"currency\":\"EUR\",\"taxCents\":200,\"cardToken\":\"SYNTHETIC-SECRET\",\"primaryFails\":true}";
 ResultActions submit(String key, String body) throws Exception { return mvc.perform(post("/receipts").header("Idempotency-Key",key).contentType(MediaType.APPLICATION_JSON).content(body)); }
 @Test void duplicateDoesNotCreateSecondReceiptOrEvent() throws Exception {
  submit("dupe",text).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value("dupe"));
  submit("dupe",text).andExpect(status().isOk());
  assertThat(db.queryForObject("select count(*) from receipts where id='dupe'",Integer.class)).isEqualTo(1);
  assertThat(db.queryForObject("select count(*) from outbox where receipt_id='dupe'",Integer.class)).isEqualTo(1);
 }
 @Test void changedPayloadConflicts() throws Exception {
  submit("change",text).andExpect(status().isCreated());
  submit("change",text.replace("1200","1300")).andExpect(status().isConflict());
 }
 @Test void primaryFailureFallsBackAndDuplicateWorkerNoop() throws Exception {
  submit("failover",text).andExpect(status().isCreated()).andExpect(jsonPath("$.provider").value("FALLBACK"));
  mvc.perform(post("/worker/failover")).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("DONE")).andExpect(jsonPath("$.attempts").value(1));
  mvc.perform(post("/worker/failover")).andExpect(status().isOk()).andExpect(jsonPath("$.attempts").value(1));
  assertThat(db.queryForObject("select count(*) from ledger where receipt_id='failover'",Integer.class)).isEqualTo(1);
 }
 @Test void interruptedPostingRetriesWithoutPartialLedger() throws Exception {
  submit("retry",text).andExpect(status().isCreated());
  mvc.perform(post("/worker/retry?fail=true")).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("PENDING"));
  assertThat(db.queryForObject("select count(*) from ledger where receipt_id='retry'",Integer.class)).isZero();
  mvc.perform(post("/worker/retry")).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("DONE")).andExpect(jsonPath("$.attempts").value(2));
 }
 @Test void invalidTaxRejectedAndNoWrites() throws Exception {
  submit("bad",text.replace("\"taxCents\":200","\"taxCents\":9999")).andExpect(status().isBadRequest());
  assertThat(db.queryForObject("select count(*) from receipts where id='bad'",Integer.class)).isZero();
  assertThat(db.queryForObject("select count(*) from outbox where receipt_id='bad'",Integer.class)).isZero();
 }
 @Test void poisonEventDeadLettersWithoutPosting() throws Exception {
  submit("poison",text).andExpect(status().isCreated());
  for(int i=0;i<3;i++) mvc.perform(post("/worker/poison?fail=true")).andExpect(status().isOk());
  mvc.perform(post("/worker/poison")).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("DEAD_LETTER")).andExpect(jsonPath("$.attempts").value(3));
  assertThat(db.queryForObject("select count(*) from ledger where receipt_id='poison'",Integer.class)).isZero();
 }
 @Test void paymentTokenIsNeverReturnedOrPersisted() throws Exception {
  submit("private",text).andExpect(status().isCreated());
  mvc.perform(get("/receipts/private")).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("SYNTHETIC-SECRET"))));
  assertThat(db.queryForList("select * from receipts where id='private'").toString()).doesNotContain("SYNTHETIC-SECRET");
  assertThat(db.queryForList("select * from outbox where receipt_id='private'").toString()).doesNotContain("SYNTHETIC-SECRET");
 }
}
