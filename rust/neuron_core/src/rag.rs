pub fn chunk_text(text: &str, chunk_size_chars: i32, overlap_chars: i32) -> Vec<String> {
    let normalized_owned = text.replace("\r\n", "\n");
    let normalized = normalized_owned.trim();
    if normalized.is_empty() {
        return Vec::new();
    }

    let chars: Vec<char> = normalized.chars().collect();
    let total = chars.len();
    let safe_size = chunk_size_chars.clamp(120, 4000) as usize;
    let safe_overlap = overlap_chars.clamp(0, (safe_size / 2) as i32) as usize;

    let mut chunks = Vec::new();
    let mut start = 0usize;
    while start < total {
        let mut end = (start + safe_size).min(total);
        if end < total {
            let min_break = start + safe_size / 2;
            let mut idx = end;
            while idx > min_break {
                let c = chars[idx];
                if c == '\n' || c == '.' || c == ' ' {
                    end = idx + 1;
                    break;
                }
                idx -= 1;
            }
        }
        let piece: String = chars[start..end].iter().collect();
        let trimmed = piece.trim();
        if !trimmed.is_empty() {
            chunks.push(trimmed.to_string());
        }
        if end >= total {
            break;
        }
        let next_start = end.saturating_sub(safe_overlap);
        start = next_start.max(start + 1);
    }
    chunks
}

pub fn encode_json_string_array(items: &[String]) -> String {
    let mut out = String::with_capacity(items.iter().map(|s| s.len() + 4).sum::<usize>() + 2);
    out.push('[');
    for (idx, item) in items.iter().enumerate() {
        if idx > 0 {
            out.push(',');
        }
        out.push('"');
        for ch in item.chars() {
            match ch {
                '"' => out.push_str("\\\""),
                '\\' => out.push_str("\\\\"),
                '\n' => out.push_str("\\n"),
                '\r' => out.push_str("\\r"),
                '\t' => out.push_str("\\t"),
                c if (c as u32) < 0x20 => {
                    use std::fmt::Write;
                    let _ = write!(out, "\\u{:04x}", c as u32);
                }
                c => out.push(c),
            }
        }
        out.push('"');
    }
    out.push(']');
    out
}

/// Single-pass state-machine cleaner for `word/document.xml` preserving paragraph breaks,
/// line breaks (`<w:br/>`), and tabs (`<w:tab/>`) with zero catastrophic regex backtracking.
pub fn clean_docx_xml(raw_xml: &str) -> String {
    let mut stripped = String::with_capacity(raw_xml.len() / 2);
    let bytes = raw_xml.as_bytes();
    let mut i = 0usize;
    while i < bytes.len() {
        if bytes[i] == b'<' {
            let tag_start = i + 1;
            let mut tag_end = tag_start;
            while tag_end < bytes.len() && bytes[tag_end] != b'>' {
                tag_end += 1;
            }
            if tag_end < bytes.len() {
                let tag_body = &raw_xml[tag_start..tag_end];
                let tag_name = tag_body
                    .split(|c: char| c.is_whitespace() || c == '/')
                    .next()
                    .unwrap_or("");
                if tag_name.eq_ignore_ascii_case("/w:p") || tag_name.eq_ignore_ascii_case("w:br") {
                    stripped.push('\n');
                } else if tag_name.eq_ignore_ascii_case("w:tab") {
                    stripped.push(' ');
                }
                i = tag_end + 1;
                continue;
            }
        }
        if let Some(ch) = raw_xml[i..].chars().next() {
            stripped.push(ch);
            i += ch.len_utf8();
        } else {
            break;
        }
    }

    let decoded = stripped
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'");

    // Collapse runs of 3+ consecutive newlines down to 2
    let mut final_out = String::with_capacity(decoded.len());
    let mut nl_count = 0usize;
    for ch in decoded.trim().chars() {
        if ch == '\n' {
            nl_count += 1;
            if nl_count <= 2 {
                final_out.push(ch);
            }
        } else {
            nl_count = 0;
            final_out.push(ch);
        }
    }
    final_out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn clean_docx_xml_preserves_paragraphs_and_entities() {
        let xml = r#"<w:document><w:body><w:p><w:r><w:t>Hello &amp; Welcome</w:t></w:r><w:br/><w:r><w:t>Tab</w:t><w:tab/><w:t>&lt;OK&gt;</w:t></w:r></w:p></w:body></w:document>"#;
        let out = clean_docx_xml(xml);
        assert_eq!(out, "Hello & Welcome\nTab <OK>");
    }

    #[test]
    fn chunk_text_handles_utf8_safely() {
        let text = "Halo dunia! ".repeat(30);
        let chunks = chunk_text(&text, 140, 20);
        assert!(chunks.len() >= 2);
        let json = encode_json_string_array(&chunks);
        assert!(json.starts_with('[') && json.ends_with(']'));
    }
}
