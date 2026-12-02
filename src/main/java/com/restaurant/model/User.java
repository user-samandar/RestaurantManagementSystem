package com.restaurant.model;

import com.restaurant.model.enums.UserRole;
import com.restaurant.util.PasswordHasher;

import java.time.LocalDateTime;

/**
 * Represents an authenticated system user (employee).
 *
 * <p>The {@link UserRole} field drives dashboard routing after login
 * (see {@code DashboardRouter}): one dashboard per role.</p>
 *
 * <p><b>Encapsulation:</b> the password field has <em>no getter</em> —
 * once set, it can only be verified through {@link #checkPassword(String)}.
 * This prevents accidental leaking of credentials in logs or UI.</p>
 *
 * <p>The field holds a salted PBKDF2 hash (see {@link PasswordHasher}).
 * Old plain-text values are still accepted once and replaced by a hash
 * right after a successful login.</p>
 */
public class User {

    private int userId;
    private String username;
    private String password;   // PBKDF2 hash (or legacy plain text) — write-only outside this class
    private String fullName;
    private String email;
    private String phone;
    private UserRole role;
    private Integer branchId;  // nullable — managers without a branch are system-wide
    private boolean active;
    private LocalDateTime createdAt;

    public User() { this.active = true; }

    public User(int userId, String username, String password,
                UserRole role, Integer branchId) {
        this.userId = userId;
        this.username = username;
        this.password = password;
        this.role = role;
        this.branchId = branchId;
        this.active = true;
    }

    // ── Getters & Setters ───────────────────────────────────

    public int getUserId()                          { return userId; }
    public void setUserId(int userId)               { this.userId = userId; }

    public String getUsername()                      { return username; }
    public void setUsername(String username)         { this.username = username; }

    /**
     * Sets the password value — either a plain-text password that the DAO
     * will hash on insert, or a hash loaded from the database.
     * For authentication, use {@link #checkPassword(String)}.
     */
    public void setPassword(String password)        { this.password = password; }

    /**
     * Verifies a candidate password against the stored hash.
     *
     * @param candidate the plain-text password entered at login
     * @return {@code true} if it matches
     */
    public boolean checkPassword(String candidate) {
        return PasswordHasher.verify(candidate, this.password);
    }

    /** True when the stored value is plain text (or an outdated hash) and should be re-hashed. */
    public boolean passwordNeedsUpgrade() {
        return PasswordHasher.needsRehash(this.password);
    }

    /**
     * Returns the stored password value <b>for DAO persistence only</b>.
     * <p>Do NOT use this in UI or logging code — use {@link #checkPassword}
     * for authentication instead. This exists solely so the DAO layer
     * can write the (hashed) password to the database.</p>
     */
    public String getPasswordForStorage() { return password; }

    public String getFullName()                     { return fullName; }
    public void setFullName(String fullName)        { this.fullName = fullName; }

    public String getEmail()                        { return email; }
    public void setEmail(String email)              { this.email = email; }

    public String getPhone()                        { return phone; }
    public void setPhone(String phone)              { this.phone = phone; }

    public UserRole getRole()                       { return role; }
    public void setRole(UserRole role)              { this.role = role; }

    public Integer getBranchId()                    { return branchId; }
    public void setBranchId(Integer branchId)       { this.branchId = branchId; }

    public boolean isActive()                       { return active; }
    public void setActive(boolean active)           { this.active = active; }

    public LocalDateTime getCreatedAt()             { return createdAt; }
    public void setCreatedAt(LocalDateTime ts)      { this.createdAt = ts; }

    /** Full name when known, otherwise the username — for greetings and lists. */
    public String getDisplayName() {
        return (fullName != null && !fullName.isBlank()) ? fullName : username;
    }

    @Override
    public String toString() {
        return username + " [" + role + "]";
    }
}
