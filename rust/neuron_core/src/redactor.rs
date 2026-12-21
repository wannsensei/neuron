pub fn redact_secrets(input: &str, known_secrets: &[&str]) -> String {
    let mut text = input.to_string();
    for &secret in known_secrets {
        if secret.chars().count() >= 6 {
            text = text.replace(secret, "[REDACTED]");
        }
    }

    let bytes = text.as_bytes();
    let mut out = String::with_capacity(text.len());
    let mut i = 0usize;

    while i < bytes.len() {
        // 1. Key-value header / JSON / query secrets (preserving label prefix)
        if let Some((prefix_len, secret_len)) = match_kv_secret(&text, i) {
            out.push_str(&text[i..i + prefix_len]);
            out.push_str("[REDACTED]");
            i += prefix_len + secret_len;
            continue;
        }

        // 2. Bearer token (at boundary)
        if is_word_boundary(&text, i) {
            if let Some(total_len) = match_bearer(&text, i) {
                out.push_str("[REDACTED]");
                i += total_len;
                continue;
            }
            if let Some(total_len) = match_prefixed_token(&text, i) {
                out.push_str("[REDACTED]");
                i += total_len;
                continue;
            }
        }

        if let Some(ch) = text[i..].chars().next() {
            out.push(ch);
            i += ch.len_utf8();
        } else {
            break;
        }
    }
    out
}

fn is_word_boundary(s: &str, byte_idx: usize) -> bool {
    if byte_idx == 0 {
        return true;
    }
    match s[..byte_idx].chars().next_back() {
        Some(prev) => !(prev.is_ascii_alphanumeric() || prev == '_'),
        None => true,
    }
}

fn is_token_char(b: u8) -> bool {
    b.is_ascii_alphanumeric() || matches!(b, b'.' | b'_' | b'-' | b'+' | b'/' | b'=')
}

fn is_dash_alnum(b: u8) -> bool {
    b.is_ascii_alphanumeric() || matches!(b, b'_' | b'-')
}

fn match_bearer(s: &str, idx: usize) -> Option<usize> {
    let rest = &s[idx..];
    if rest.len() < 19 || !rest[..6].eq_ignore_ascii_case("bearer") {
        return None;
    }
    let b = rest.as_bytes();
    let mut j = 6;
    while j < b.len() && b[j].is_ascii_whitespace() {
        j += 1;
    }
    if j == 6 {
        return None;
    }
    let tok_start = j;
    while j < b.len() && is_token_char(b[j]) {
        j += 1;
    }
    if j - tok_start >= 12 {
        Some(j)
    } else {
        None
    }
}

fn match_prefixed_token(s: &str, idx: usize) -> Option<usize> {
    let rest = &s[idx..];
    let prefixes: &[(&str, usize, bool)] = &[
        ("sk-proj-", 12, false),
        ("sk-ant-", 12, false),
        ("sk-", 12, false),
        ("hms-", 12, true),
        ("gsk_", 12, false),
        ("xai-", 12, false),
        ("or-", 12, false),
        ("r8_", 12, false),
        ("AQ.", 16, true),
        ("AIza", 20, false),
        ("ghp_", 16, false),
    ];
    for &(pfx, min_tail, allow_dot) in prefixes {
        if rest.starts_with(pfx) {
            let b = rest.as_bytes();
            let mut j = pfx.len();
            while j < b.len() {
                let ok = if allow_dot {
                    is_dash_alnum(b[j]) || b[j] == b'.'
                } else {
                    is_dash_alnum(b[j])
                };
                if !ok {
                    break;
                }
                j += 1;
            }
            if j - pfx.len() >= min_tail {
                return Some(j);
            }
        }
    }
    None
}

fn match_kv_secret(s: &str, idx: usize) -> Option<(usize, usize)> {
    let rest = &s[idx..];
    let lower_head: String = rest.chars().take(32).collect::<String>().to_ascii_lowercase();

    if lower_head.starts_with("?key=") || lower_head.starts_with("&key=") {
        let mut j = 5;
        let b = rest.as_bytes();
        while j < b.len() && (b[j].is_ascii_alphanumeric() || matches!(b[j], b'.' | b'_' | b'-')) {
            j += 1;
        }
        if j - 5 >= 8 {
            return Some((5, j - 5));
        }
        return None;
    }

    let kv_labels: &[(&str, bool)] = &[
        ("authorization", true),
        ("x-goog-api-key", false),
        ("x-api-key", false),
        ("api_key", false),
        ("api-key", false),
        ("apikey", false),
        ("password", false),
        ("secret", false),
    ];

    for &(label, allow_bearer) in kv_labels {
        if lower_head.starts_with(label) {
            // Require start boundary for alphanumeric labels
            if !is_word_boundary(s, idx) {
                continue;
            }
            let b = rest.as_bytes();
            let mut j = label.len();
            while j < b.len() && b[j] == b' ' {
                j += 1;
            }
            if j >= b.len() || (b[j] != b':' && b[j] != b'=') {
                continue;
            }
            j += 1;
            while j < b.len() && b[j] == b' ' {
                j += 1;
            }
            if label != "password" && j < b.len() && (b[j] == b'"' || b[j] == b'\'') {
                j += 1;
            } else if label == "password" && j < b.len() && (b[j] == b'"' || b[j] == b'\'') {
                j += 1;
            }
            if allow_bearer
                && j + 6 <= b.len()
                && rest[j..j + 6].eq_ignore_ascii_case("bearer")
            {
                let mut k = j + 6;
                while k < b.len() && b[k] == b' ' {
                    k += 1;
                }
                if k > j + 6 {
                    j = k;
                }
            }
            let prefix_len = j;
            if label == "password" {
                while j < b.len()
                    && !b[j].is_ascii_whitespace()
                    && !matches!(b[j], b'"' | b'\'' | b',' | b';' | b'}')
                {
                    j += 1;
                }
                if j > prefix_len {
                    let mut consumed = j - prefix_len;
                    if j < b.len() && (b[j] == b'"' || b[j] == b'\'') {
                        consumed += 1;
                    }
                    return Some((prefix_len, consumed));
                }
            } else {
                while j < b.len() && is_token_char(b[j]) {
                    j += 1;
                }
                if j - prefix_len >= 8 {
                    let mut consumed = j - prefix_len;
                    if j < b.len() && (b[j] == b'"' || b[j] == b'\'') {
                        consumed += 1;
                    }
                    return Some((prefix_len, consumed));
                }
            }
        }
    }
    None
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn redacts_modern_keys_headers_and_known_secrets() {
        let raw = "Error Authorization: Bearer secretToken12345 url=https://x.test?key=mySecretKey123 hms-abcdefghijklmnop AQ.FakeSyntheticTestKey123456 custom-token-99";
        let out = redact_secrets(raw, &["custom-token-99"]);
        assert!(!out.contains("secretToken12345"));
        assert!(!out.contains("mySecretKey123"));
        assert!(!out.contains("hms-abcdefghijklmnop"));
        assert!(!out.contains("AQ.FakeSyntheticTestKey"));
        assert!(!out.contains("custom-token-99"));
        assert!(out.contains("Authorization: Bearer [REDACTED]"));
    }
}
