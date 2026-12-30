package com.nexabank.banking;

import com.nexabank.auth.AuthService;
import com.nexabank.exception.GlobalExceptionHandler;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.security.Principal;
import java.util.*;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class BankingController {
    private final JdbcTemplate db;
    private final AuthService auth;
    private final PostingService postings;

    BankingController(JdbcTemplate db, AuthService auth, PostingService postings) {
        this.db=db;
        this.auth=auth;
        this.postings=postings;
    }

    private UUID actor(Principal p, String role) {
        return switch(role) {
            case "customer" -> auth.customer(p.getName()).id();
            case "employee" -> auth.employee(p.getName()).id();
            case "admin" -> auth.admin(p.getName()).id();
            default -> throw new IllegalArgumentException();
        };
    }

    @PostMapping("/customer/transfers")
    public PostingService.Receipt transfer(Principal p,@RequestBody PostingService.Order order) {
        return postings.post(p.getName(),"TRANSFER",order);
    }

    @PostMapping("/employee/{kind:deposits|withdrawals}")
    public PostingService.Receipt cash(Principal p,@PathVariable String kind,@RequestBody PostingService.Order order) {
        return postings.post(p.getName(),kind.equals("deposits") ? "DEPOSIT" : "WITHDRAWAL",order);
    }

    @PostMapping("/admin/reversals")
    public PostingService.Receipt reverse(Principal p,@RequestBody PostingService.Order order) {
        return postings.post(p.getName(),"REVERSAL",order);
    }

    @ExceptionHandler(PostingService.Declined.class)
    public ProblemDetail declined(PostingService.Declined error) {
        // Posting transaction has rolled back before this independent write.
        db.update("insert into audit_logs(actor_id,action,resource_id,result) values(?,'POSTING',?,'DECLINED')",
            error.actor,error.getMessage());
        return GlobalExceptionHandler.problem(HttpStatus.CONFLICT,"DECLINED",error.getMessage());
    }

    private void audit(UUID who,String action,Object id) {
        db.update("insert into audit_logs(actor_id,action,resource_id) values(?,?,?)",who,action,id.toString());
    }

    private void requireOne(int count) {
        if (count!=1) throw new IllegalArgumentException();
    }

    @GetMapping("/{role}/banking")
    @Transactional(readOnly=true, isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Map<String,Object> dashboard(Principal p,@PathVariable String role) {
        UUID who=actor(p,role);
        boolean customer=role.equals("customer");
        Map<String,Object> data=new LinkedHashMap<>();
        data.put("limits",db.queryForMap("""
            select per_transaction::text,daily_transfer::text,daily_withdrawal::text,daily_count
            from transaction_limits where currency='INR'
            """));
        data.put("tickets",db.queryForList("""
            select t.id,t.subject,t.status,u.email,staff.email as assignee from support_tickets t
            join users u on u.id=t.customer_id left join users staff on staff.id=t.assignee_id
            where (? or customer_id=?) order by updated_at desc,t.id
            """,!customer,who));
        data.put("messages",db.queryForList("""
            select m.ticket_id,m.body,m.created_at,u.email from support_ticket_messages m
            join support_tickets t on t.id=m.ticket_id join users u on u.id=m.author_id
            where (? or t.customer_id=?) order by m.id
            """,!customer,who));
        if (!role.equals("admin"))
            data.put("beneficiaries",db.queryForList("""
                select b.id,b.nickname,b.status,a.number,p.full_name as recipient,c.full_name as requester
                from beneficiaries b join bank_accounts a on a.id=b.destination_id
                join customer_profiles p on p.user_id=a.customer_id join customer_profiles c on c.user_id=b.customer_id
                where (case when ? then b.customer_id=? else b.status='PENDING' end) order by b.created_at,b.id
                """,customer,who));
        if (customer) {
            data.put("history",db.queryForList("""
                select a.number,t.reference,t.created_at,t.type,l.side,l.amount::text,l.balance_after::text,
                    case when other.customer_id is null then 'Cash' else other.number end as counterpart,
                    r.id is not null as reversed,orig.reference as original
                from ledger_entries l join bank_accounts a on a.id=l.account_id
                join transactions t on t.id=l.transaction_id
                join bank_accounts other on other.id=case when l.side='DEBIT' then t.destination_id else t.source_id end
                left join transactions r on r.reversal_of=t.id left join transactions orig on orig.id=t.reversal_of
                where a.customer_id=? order by l.id desc
                """,who));
            data.put("notifications",db.queryForList("""
                select n.id,n.message,n.created_at,n.read_at,t.reference from notifications n
                left join transactions t on t.id=n.transaction_id where n.user_id=? order by n.created_at desc,n.id
                """,who));
            return data;
        }
        data.put("history",db.queryForList("""
            select t.reference,t.created_at,t.type,s.number as source,d.number as destination,t.amount::text,
                r.id is not null as reversed,orig.reference as original
            from transactions t join bank_accounts s on s.id=t.source_id join bank_accounts d on d.id=t.destination_id
            left join transactions r on r.reversal_of=t.id left join transactions orig on orig.id=t.reversal_of
            order by t.created_at desc,t.id
            """));
        data.put("alerts",db.queryForList("""
            select a.id,t.reference,t.type,t.amount::text,a.rule,a.status,u.email as reviewer from suspicious_activity_alerts a
            join transactions t on t.id=a.transaction_id left join users u on u.id=a.reviewer_id order by a.created_at desc
            """));
        if (role.equals("admin")) {
            data.put("users",db.queryForList("""
                select u.id,u.email,u.status,r.name as role,u.email_verified_at is not null as verified
                from users u join user_roles ur on ur.user_id=u.id join roles r on r.id=ur.role_id order by u.email
                """));
            data.put("audit",db.queryForList("""
                select l.created_at,u.email,l.action,l.resource_id,l.result from audit_logs l
                left join users u on u.id=l.actor_id order by l.id desc
                """));
            data.put("report",db.queryForMap("""
                select count(*) filter(where customer_id is not null and opened_at is not null) as accounts,
                    coalesce(sum(balance) filter(where customer_id is not null),0)::text as deposits,
                    count(*) filter(where balance<>coalesce(net,0)) as discrepancies
                from bank_accounts a left join
                    (select account_id,sum(case when side='CREDIT' then amount else -amount end) net
                     from ledger_entries group by account_id) x on x.account_id=a.id
                """));
        }
        return data;
    }

    record Beneficiary(@NotBlank @Size(max=50) String nickname,@NotBlank @Pattern(regexp="[0-9]{12}") String number) {}

    @PostMapping("/customer/beneficiaries")
    @Transactional
    public void add(Principal p,@Valid @RequestBody Beneficiary form) {
        UUID who=actor(p,"customer");
        requireOne(db.update("""
            insert into beneficiaries(customer_id,destination_id,nickname)
            select c.user_id,a.id,? from bank_accounts a cross join customer_profiles c
            where c.user_id=? and c.verification_status='VERIFIED' and a.number=? and a.status='ACTIVE'
            and a.customer_id is not null on conflict do nothing
            """,form.nickname(),who,form.number()));
        audit(who,"BENEFICIARY REQUEST",form.number());
    }

    @PostMapping("/customer/beneficiaries/{id}/remove")
    @Transactional
    public void remove(Principal p,@PathVariable UUID id) {
        UUID who=actor(p,"customer");
        requireOne(db.update("delete from beneficiaries where id=? and customer_id=?",id,who));
        audit(who,"BENEFICIARY REMOVED",id);
    }

    @PostMapping("/employee/beneficiaries/{id}/{decision:approve|reject}")
    @Transactional
    public void review(Principal p,@PathVariable UUID id,@PathVariable String decision) {
        UUID who=actor(p,"employee");
        String status=decision.equals("approve")?"APPROVED":"REJECTED";
        requireOne(db.update("""
            update beneficiaries set status=?,reviewer_id=? where id=? and status='PENDING' and customer_id<>?
            """,status,who,id,who));
        audit(who,"BENEFICIARY "+status,id);
    }

    @PostMapping("/customer/read")
    public void read(Principal p) {
        db.update("update notifications set read_at=now() where user_id=? and read_at is null",actor(p,"customer"));
    }

    record Ticket(@NotBlank @Size(max=100) String subject,@NotBlank @Size(max=1000) String message) {}
    record Reply(@NotBlank @Size(max=1000) String message) {}

    @PostMapping("/customer/tickets")
    @Transactional
    public void ticket(Principal p,@Valid @RequestBody Ticket form) {
        UUID who=actor(p,"customer"), id=UUID.randomUUID();
        db.update("insert into support_tickets(id,customer_id,subject) values(?,?,?)",id,who,form.subject());
        message(who,id,form.message());
    }

    private void message(UUID who,UUID id,String body) {
        db.update("insert into support_ticket_messages(ticket_id,author_id,body) values(?,?,?)",id,who,body);
        audit(who,"TICKET MESSAGE",id);
    }

    @PostMapping("/{role}/tickets/{id}/reply")
    @Transactional
    public void reply(Principal p,@PathVariable String role,@PathVariable UUID id,@Valid @RequestBody Reply form) {
        UUID who=actor(p,role);
        boolean customer=role.equals("customer");
        requireOne(db.update("""
            update support_tickets set updated_at=now(),assignee_id=case when ? then assignee_id else ? end,
            status=case when ? then status else 'ASSIGNED' end
            where id=? and status<>'CLOSED' and (? or customer_id=?)
            """,customer,who,customer,id,!customer,who));
        message(who,id,form.message());
    }

    @PostMapping("/{role:employee|admin}/tickets/{id}/close")
    @Transactional
    public void close(Principal p,@PathVariable String role,@PathVariable UUID id) {
        UUID who=actor(p,role);
        requireOne(db.update("update support_tickets set status='CLOSED',updated_at=now(),assignee_id=? where id=? and status<>'CLOSED'",who,id));
        audit(who,"TICKET CLOSED",id);
    }

    @PostMapping("/{role:employee|admin}/alerts/{id}/{decision:resolve|escalate}")
    @Transactional
    public void alert(Principal p,@PathVariable String role,@PathVariable UUID id,@PathVariable String decision) {
        UUID who=actor(p,role);
        String status=decision.equals("resolve")?"RESOLVED":"ESCALATED";
        requireOne(db.update("""
            update suspicious_activity_alerts set status=?,reviewer_id=?,reviewed_at=now()
            where id=? and (status='OPEN' or (status='ESCALATED' and ?))
            """,status,who,id,role.equals("admin") && status.equals("RESOLVED")));
        audit(who,"ALERT "+status,id);
    }

    record Limits(BigDecimal per_transaction,BigDecimal daily_transfer,BigDecimal daily_withdrawal,
                  @NotNull @Positive Integer daily_count) {}

    @PostMapping("/admin/limits")
    @Transactional
    public void limits(Principal p,@Valid @RequestBody Limits form) {
        UUID who=actor(p,"admin");
        PostingService.validateAmount(form.per_transaction());
        PostingService.validateAmount(form.daily_transfer());
        PostingService.validateAmount(form.daily_withdrawal());
        db.update("""
            update transaction_limits set per_transaction=?,daily_transfer=?,daily_withdrawal=?,daily_count=?,
            updated_by=?,updated_at=now() where currency='INR'
            """,form.per_transaction(),form.daily_transfer(),form.daily_withdrawal(),form.daily_count(),who);
        audit(who,"LIMITS",form);
    }

    @PostMapping("/admin/users/{id}/{action:suspend|activate|employee|customer|admin}")
    @Transactional
    public void access(Principal p,@PathVariable UUID id,@PathVariable String action) {
        UUID who=actor(p,"admin");
        if (who.equals(id)) throw new IllegalArgumentException();
        requireOne(db.queryForList("""
            select id from users where id=? and email_verified_at is not null and status<>'CLOSED' for update
            """,id).size());
        if (action.equals("suspend") || action.equals("activate")) {
            db.update("update users set status=? where id=?",action.equals("activate")?"ACTIVE":"SUSPENDED",id);
        } else {
            // Keep customer records separate from staff identities.
            requireOne(db.update("""
                update user_roles set role_id=(select id from roles where name=?)
                where user_id=? and not exists (select from customer_profiles where user_id=?)
                """,action.toUpperCase(Locale.ROOT),id,id));
        }
        db.update("update refresh_tokens set revoked_at=now() where user_id=? and revoked_at is null",id);
        audit(who,"USER "+action,id);
    }
}
