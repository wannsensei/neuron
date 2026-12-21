const OPEN_TAGS: [&str; 3] = ["<think>", "<thinking>", "<reasoning>"];
const CLOSE_TAGS: [&str; 3] = ["</think>", "</thinking>", "</reasoning>"];
const MAX_TAG_LEN: usize = 12;

pub struct SplitOutput {
    pub in_think: bool,
    pub carry: String,
    pub reasoning: String,
    pub text: String,
}

/// Conservative token estimator matching Kotlin's `TokenEstimator.estimateTokens`.
/// Uses UTF-16 code-unit length so counts match JVM `String.length` cleanly.
pub fn estimate_tokens(text: &str) -> i32 {
    if text.trim().is_empty() {
        return 0;
    }
    let words = text.split_whitespace().count();
    let utf16_len = text.encode_utf16().count();
    let by_chars = (utf16_len + 3) / 4;
    let by_words = ((words as f64) * 1.3) as usize;
    by_chars.max(by_words).max(1) as i32
}

/// Stateless chunk splitter for inline `<think>`, `<thinking>`, and `<reasoning>` tags.
/// Caller persists `(in_think, carry)` between SSE chunks so no Rust heap handle can leak.
pub fn split_think_chunk(in_think_initial: bool, carry_in: &str, chunk: &str) -> SplitOutput {
    if chunk.is_empty() {
        return SplitOutput {
            in_think: in_think_initial,
            carry: carry_in.to_string(),
            reasoning: String::new(),
            text: String::new(),
        };
    }

    let mut combined = String::with_capacity(carry_in.len() + chunk.len());
    combined.push_str(carry_in);
    combined.push_str(chunk);

    let mut in_think = in_think_initial;
    let mut carry = String::new();
    let mut out_text = String::new();
    let mut out_reasoning = String::new();
    let mut idx: usize = 0;

    while idx < combined.len() {
        let slice = &combined[idx..];
        let tags: &[&str] = if in_think { &CLOSE_TAGS } else { &OPEN_TAGS };

        if let Some((rel_pos, tag_len)) = find_earliest_ascii_ci(slice, tags) {
            let chunk_part = &slice[..rel_pos];
            if in_think {
                out_reasoning.push_str(chunk_part);
            } else {
                out_text.push_str(chunk_part);
            }
            in_think = !in_think;
            idx += rel_pos + tag_len;
        } else {
            let hold = partial_suffix_byte_len(slice, tags);
            let split_at = slice.len() - hold;
            if split_at > 0 {
                let chunk_part = &slice[..split_at];
                if in_think {
                    out_reasoning.push_str(chunk_part);
                } else {
                    out_text.push_str(chunk_part);
                }
            }
            if hold > 0 {
                carry.push_str(&slice[split_at..]);
            }
            break;
        }
    }

    SplitOutput {
        in_think,
        carry,
        reasoning: out_reasoning,
        text: out_text,
    }
}

/// Finds the earliest ASCII case-insensitive match among `tags` inside UTF-8 `haystack`.
/// All tags are pure ASCII, so byte offsets always land cleanly on valid UTF-8 boundaries.
fn find_earliest_ascii_ci(haystack: &str, tags: &[&str]) -> Option<(usize, usize)> {
    let hb = haystack.as_bytes();
    let mut best: Option<(usize, usize)> = None;

    for &tag in tags {
        let tb = tag.as_bytes();
        if tb.len() > hb.len() {
            continue;
        }
        let max_start = hb.len() - tb.len();
        for start in 0..=max_start {
            if let Some((best_pos, _)) = best {
                if start >= best_pos {
                    break;
                }
            }
            if hb[start..start + tb.len()].eq_ignore_ascii_case(tb) {
                best = Some((start, tb.len()));
                break;
            }
        }
    }
    best
}

/// Returns the longest suffix byte length (strictly `< MAX_TAG_LEN`) that could start any tag.
/// Only checks ASCII byte suffixes, so `slice.len() - hold` is guaranteed a UTF-8 boundary.
fn partial_suffix_byte_len(slice: &str, tags: &[&str]) -> usize {
    let sb = slice.as_bytes();
    let max_len = sb.len().min(MAX_TAG_LEN - 1);
    for len in (1..=max_len).rev() {
        let suffix = &sb[sb.len() - len..];
        if !suffix.is_ascii() {
            continue;
        }
        if tags
            .iter()
            .any(|tag| tag.len() >= len && tag.as_bytes()[..len].eq_ignore_ascii_case(suffix))
        {
            return len;
        }
    }
    0
}

pub fn encode_split_json(out: &SplitOutput) -> String {
    let mut s = String::with_capacity(64 + out.carry.len() + out.reasoning.len() + out.text.len());
    s.push_str("{\"inThink\":");
    s.push_str(if out.in_think { "true" } else { "false" });
    s.push_str(",\"carry\":");
    push_json_string(&mut s, &out.carry);
    s.push_str(",\"reasoning\":");
    push_json_string(&mut s, &out.reasoning);
    s.push_str(",\"text\":");
    push_json_string(&mut s, &out.text);
    s.push('}');
    s
}

fn push_json_string(dst: &mut String, input: &str) {
    dst.push('"');
    for ch in input.chars() {
        match ch {
            '"' => dst.push_str("\\\""),
            '\\' => dst.push_str("\\\\"),
            '\n' => dst.push_str("\\n"),
            '\r' => dst.push_str("\\r"),
            '\t' => dst.push_str("\\t"),
            c if (c as u32) < 0x20 => {
                dst.push_str(&format!("\\u{:04x}", c as u32));
            }
            c => dst.push(c),
        }
    }
    dst.push('"');
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn estimate_tokens_matches_heuristic() {
        assert_eq!(estimate_tokens(""), 0);
        assert_eq!(estimate_tokens("   \n\t "), 0);
        assert_eq!(estimate_tokens("hello"), 2);
        assert_eq!(estimate_tokens("halo dunia apa kabar hari ini"), 8);
    }

    #[test]
    fn splits_think_tags_across_chunk_boundaries() {
        let s1 = split_think_chunk(false, "", "Intro <thi");
        assert!(!s1.in_think);
        assert_eq!(s1.text, "Intro ");
        assert_eq!(s1.carry, "<thi");

        let s2 = split_think_chunk(s1.in_think, &s1.carry, "nk>Step 1</TH");
        assert!(s2.in_think);
        assert_eq!(s2.reasoning, "Step 1");
        assert_eq!(s2.carry, "</TH");

        let s3 = split_think_chunk(s2.in_think, &s2.carry, "INK>Done!");
        assert!(!s3.in_think);
        assert_eq!(s3.text, "Done!");
        assert_eq!(s3.carry, "");
    }

    #[test]
    fn handles_utf8_emoji_and_indonesian_text() {
        let out = split_think_chunk(false, "", "Halo ✨ <reasoning>Cek logika 🧠</reasoning> Jawab!");
        assert!(!out.in_think);
        assert_eq!(out.reasoning, "Cek logika 🧠");
        assert_eq!(out.text, "Halo ✨  Jawab!");
        let json = encode_split_json(&out);
        assert!(json.contains("\"inThink\":false"));
        assert!(json.contains("Cek logika 🧠"));
    }
}
