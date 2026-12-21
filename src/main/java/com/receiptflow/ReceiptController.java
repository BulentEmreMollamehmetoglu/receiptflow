package com.receiptflow;
import java.util.Map;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
public class ReceiptController {
 private final ReceiptService service;
 public ReceiptController(ReceiptService service){this.service=service;}
 @PostMapping("/receipts")
 public ResponseEntity<ReceiptService.Receipt> submit(@RequestHeader("Idempotency-Key") String key,
    @RequestBody ReceiptService.ReceiptInput body){
  var submission=service.submit(key,body);
  return ResponseEntity.status(submission.created()?HttpStatus.CREATED:HttpStatus.OK).body(submission.receipt());
 }
 @GetMapping("/receipts/{id}")
 public ReceiptService.Receipt receipt(@PathVariable String id){return service.get(id);}
 @GetMapping("/outbox/{id}")
 public ReceiptService.Job outbox(@PathVariable String id){return service.job(id);}
 @PostMapping("/worker/{id}")
 public ReceiptService.Job runWorker(@PathVariable String id,@RequestParam(defaultValue="false") boolean fail){return service.process(id,fail);}
 @GetMapping("/metrics")
 public Map<String,Integer> metrics(){return service.metrics();}
}
