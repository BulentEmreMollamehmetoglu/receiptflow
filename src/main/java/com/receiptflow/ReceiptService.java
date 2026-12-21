package com.receiptflow;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
public class ReceiptService {
 private final JdbcTemplate db;
 private final TransactionTemplate tx;
 public ReceiptService(JdbcTemplate db, TransactionTemplate tx) { this.db=db; this.tx=tx; }

 public record ReceiptInput(String merchant, long amountCents, String currency, long taxCents,
                            String cardToken, boolean primaryFails) {}
 public record Receipt(String id, String merchant, long amountCents, String currency, long taxCents,
                       String provider, boolean primaryFails) {}
 public record Submission(Receipt receipt, boolean created) {}
 public record Job(String receiptId, String state, int attempts, String lastError) {}

 // Synthetic structured receipt fixture, not an OCR or LLM implementation.
 public synchronized Submission submit(String id, ReceiptInput raw) {
  if(id==null || !id.matches("[A-Za-z0-9_-]{1,64}") || raw==null ||
      raw.merchant()==null || !raw.merchant().matches("[A-Za-z][A-Za-z .'-]{0,99}") ||
      raw.amountCents()<=0 || raw.amountCents()>1_000_000_000L ||
      !Set.of("EUR","USD","GBP").contains(Objects.toString(raw.currency(),"")) ||
      raw.taxCents()<0 || raw.taxCents()>raw.amountCents())
   throw new ResponseStatusException(BAD_REQUEST,"Invalid synthetic receipt");
  // Do not pass cardToken to the simulated provider or store it.
  String provider=raw.primaryFails() ? "FALLBACK" : "PRIMARY";
  Receipt extracted=new Receipt(id,raw.merchant().strip(),raw.amountCents(),raw.currency(),
      raw.taxCents(),provider,raw.primaryFails());
  return tx.execute(status->{
   Optional<Receipt> existing=find(id);
   if(existing.isPresent()){
    if(!existing.get().equals(extracted)) throw new ResponseStatusException(CONFLICT,"Key already used");
    return new Submission(existing.get(),false);
   }
   db.update("insert into receipts values(?,?,?,?,?,?,?)",id,extracted.merchant(),extracted.amountCents(),
       extracted.currency(),extracted.taxCents(),extracted.provider(),extracted.primaryFails());
   db.update("insert into outbox values(?,?,?,?)",id,"PENDING",0,null);
   return new Submission(extracted,true);
  });
 }
 Optional<Receipt> find(String id) {
  return db.query("select * from receipts where id=?",(rs,n)->new Receipt(
   rs.getString("id"),rs.getString("merchant"),rs.getLong("amount_cents"),rs.getString("currency"),
   rs.getLong("tax_cents"),rs.getString("provider"),rs.getBoolean("primary_failure")),id).stream().findFirst();
 }
 public Receipt get(String id) {
  return find(id).orElseThrow(()->new ResponseStatusException(NOT_FOUND));
 }
 public Job job(String id) {
  return db.query("select * from outbox where receipt_id=?",(rs,n)->new Job(id,rs.getString("state"),rs.getInt("attempts"),rs.getString("last_error")),id)
      .stream().findFirst().orElseThrow(()->new ResponseStatusException(NOT_FOUND));
 }

 // Simulates a single worker per process. Receipt and event are atomically committed;
 // failed ledger write is rolled back before recording the failure in a new transaction.
 public synchronized Job process(String id, boolean fail) {
  Job previous=job(id);
  if(!previous.state().equals("PENDING")) return previous;
  try {
   return tx.execute(status->{
    Receipt r=get(id);
    db.update("insert into ledger values(?,?,?,?)",id,r.amountCents(),r.currency(),r.taxCents());
    if(fail) throw new SimulatedFailure();
    db.update("update outbox set state='DONE',attempts=attempts+1,last_error=null where receipt_id=?",id);
    return job(id);
   });
  } catch(SimulatedFailure ex) {
   return tx.execute(status->{
    db.update("update outbox set state=?,attempts=attempts+1,last_error='POSTING_TIMEOUT' where receipt_id=?",
     previous.attempts()+1>=3 ? "DEAD_LETTER" : "PENDING",id);
    return job(id);
   });
  }
 }
 private static class SimulatedFailure extends RuntimeException {}
 public Map<String,Integer> metrics(){
  return Map.of("receipts",count("select count(*) from receipts"),
   "fallbackReceipts",count("select count(*) from receipts where provider='FALLBACK'"),
   "pending",count("select count(*) from outbox where state='PENDING'"),
   "done",count("select count(*) from outbox where state='DONE'"),
   "deadLetter",count("select count(*) from outbox where state='DEAD_LETTER'"),
   "ledgerEntries",count("select count(*) from ledger"));
 }
 private int count(String sql){return db.queryForObject(sql,Integer.class);}
}
