package com.nexabank.account;

import com.nexabank.auth.AuthService;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class AccountService {
    private final JdbcTemplate db;
    private final AuthService auth;

    AccountService(JdbcTemplate db, AuthService auth) {
        this.db = db;
        this.auth = auth;
    }

    public record Dashboard(List<Map<String,Object>> profiles, List<Map<String,Object>> accounts) {}
    static class Conflict extends RuntimeException {
        Conflict(String message) { super(message); }
    }

    private static final String PROFILES = """
        select submission_id as id, full_name as "fullName", phone, birth_date::text as "birthDate",
               address, verification_status as status from customer_profiles
        """;
    private static final String ACCOUNTS = """
        select a.id, p.full_name as "fullName", a.number, a.account_type as type,
               a.status, a.currency, a.balance::text as balance, a.version, a.created_at as "createdAt"
        from bank_accounts a join customer_profiles p on p.user_id=a.customer_id
        """;

    public Dashboard customer(String email) {
        UUID owner = auth.customer(email).id();
        return new Dashboard(db.queryForList(PROFILES + "where user_id=?", owner),
            db.queryForList(ACCOUNTS + "where a.customer_id=? order by a.created_at desc,a.id", owner));
    }

    public void submit(String email, AccountController.Profile form) {
        UUID owner = auth.customer(email).id();
        int rows = db.update("""
            insert into customer_profiles(user_id,full_name,phone,birth_date,address) values (?,?,?,?,?)
            on conflict (user_id) do update set full_name=excluded.full_name,phone=excluded.phone,
                birth_date=excluded.birth_date,address=excluded.address,verification_status='PENDING',
                reviewed_at=null,reviewed_by=null,submitted_at=now(),submission_id=excluded.submission_id
            where customer_profiles.verification_status='REJECTED'
            """, owner, form.fullName().strip(), form.phone(), form.birthDate(), form.address().strip());
        if (rows == 0) throw new Conflict("Only rejected profiles can be resubmitted.");
    }

    public void request(String email, String type) {
        UUID owner = auth.customer(email).id();
        int rows = db.update("""
            insert into bank_accounts(customer_id,account_type)
            select user_id,? from customer_profiles where user_id=? and verification_status='VERIFIED'
            on conflict (customer_id,account_type) where status='PENDING' do nothing
            """, type, owner);
        if (rows == 0) throw new Conflict("Verify your profile and check for an existing pending request.");
    }

    public Dashboard queue(String email) {
        UUID staff = auth.employee(email).id();
        return new Dashboard(db.queryForList(PROFILES +
            "where verification_status='PENDING' and user_id<>? order by submitted_at,user_id", staff),
            db.queryForList(ACCOUNTS +
            "where a.status='PENDING' and a.customer_id<>? order by a.created_at,a.id", staff));
    }

    public void reviewProfile(String email, UUID submission, boolean approve) {
        UUID staff = auth.employee(email).id();
        checkChanged(db.update("""
            update customer_profiles set verification_status=?,reviewed_by=?,reviewed_at=now()
            where submission_id=? and verification_status='PENDING' and user_id<>?
            """, approve ? "VERIFIED" : "REJECTED", staff, submission, staff));
    }

    public void reviewAccount(String email, UUID id, boolean approve) {
        UUID staff = auth.employee(email).id();
        checkChanged(db.update("""
            update bank_accounts set status=?,reviewed_by=?,updated_at=now(),version=version+1,
                number=case when ? then nextval('account_numbers')::text end,
                opened_at=case when ? then now() end
            where id=? and status='PENDING' and customer_id<>?
              and exists (select 1 from customer_profiles where user_id=customer_id and verification_status='VERIFIED')
            """, approve ? "ACTIVE" : "REJECTED", staff, approve, approve, id, staff));
    }

    public Dashboard admin(String email) {
        auth.admin(email);
        return new Dashboard(List.of(), db.queryForList(ACCOUNTS +
            "where a.status in ('ACTIVE','SUSPENDED') order by a.created_at desc,a.id"));
    }

    public void change(String email, UUID id, AccountController.Change form) {
        UUID staff = auth.admin(email).id();
        checkChanged(db.update("""
            update bank_accounts set status=?,status_changed_by=?,updated_at=now(),version=version+1
            where id=? and version=? and status=? and customer_id<>?
            """, form.status(), staff, id, form.version(),
            form.status().equals("ACTIVE") ? "SUSPENDED" : "ACTIVE", staff));
    }

    private void checkChanged(int rows) {
        if (rows != 1) throw new Conflict("This item is no longer available for that action. Refresh the list.");
    }
}
