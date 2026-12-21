pub const MAX_EXPRESSION_LENGTH: usize = 512;
pub const MAX_RECURSION_DEPTH: usize = 48;

pub fn cosine_similarity(a: &[f32], b: &[f32]) -> f32 {
    if a.len() != b.len() || a.is_empty() {
        return 0.0;
    }
    let mut dot = 0.0_f64;
    let mut norm_a = 0.0_f64;
    let mut norm_b = 0.0_f64;
    for (&x, &y) in a.iter().zip(b.iter()) {
        let xd = x as f64;
        let yd = y as f64;
        dot += xd * yd;
        norm_a += xd * xd;
        norm_b += yd * yd;
    }
    let denom = norm_a.sqrt() * norm_b.sqrt();
    if denom == 0.0 || !denom.is_finite() {
        0.0
    } else {
        (dot / denom) as f32
    }
}

pub fn eval_arithmetic(expression: &str) -> Result<f64, String> {
    if expression.trim().is_empty() {
        return Err("Expression cannot be blank".to_string());
    }
    if expression.len() > MAX_EXPRESSION_LENGTH {
        return Err(format!("Expression exceeds {MAX_EXPRESSION_LENGTH} character limit"));
    }

    let bytes = expression.as_bytes();
    let mut parser = Parser { bytes, pos: 0 };
    let val = parser.parse_expr(0)?;
    parser.skip_ws();
    if parser.pos < bytes.len() {
        return Err("Unexpected trailing characters".to_string());
    }
    if !val.is_finite() {
        return Err("Arithmetic overflow".to_string());
    }
    Ok(val)
}

struct Parser<'a> {
    bytes: &'a [u8],
    pos: usize,
}

impl<'a> Parser<'a> {
    fn skip_ws(&mut self) {
        while self.pos < self.bytes.len() && self.bytes[self.pos] == b' ' {
            self.pos += 1;
        }
    }

    fn eat(&mut self, target: u8) -> bool {
        self.skip_ws();
        if self.pos < self.bytes.len() && self.bytes[self.pos] == target {
            self.pos += 1;
            true
        } else {
            false
        }
    }

    fn parse_expr(&mut self, depth: usize) -> Result<f64, String> {
        if depth > MAX_RECURSION_DEPTH {
            return Err(format!("Expression nesting exceeds {MAX_RECURSION_DEPTH} levels"));
        }
        let mut x = self.parse_term(depth)?;
        loop {
            if self.eat(b'+') {
                x += self.parse_term(depth)?;
            } else if self.eat(b'-') {
                x -= self.parse_term(depth)?;
            } else {
                return Ok(x);
            }
        }
    }

    fn parse_term(&mut self, depth: usize) -> Result<f64, String> {
        let mut x = self.parse_factor(depth)?;
        loop {
            if self.eat(b'*') {
                x *= self.parse_factor(depth)?;
            } else if self.eat(b'/') {
                let d = self.parse_factor(depth)?;
                if d == 0.0 {
                    return Err("Division by zero".to_string());
                }
                x /= d;
            } else {
                return Ok(x);
            }
        }
    }

    fn parse_factor(&mut self, depth: usize) -> Result<f64, String> {
        if depth > MAX_RECURSION_DEPTH {
            return Err(format!("Expression nesting exceeds {MAX_RECURSION_DEPTH} levels"));
        }
        if self.eat(b'+') {
            return self.parse_factor(depth + 1);
        }
        if self.eat(b'-') {
            return Ok(-self.parse_factor(depth + 1)?);
        }
        if self.eat(b'(') {
            let x = self.parse_expr(depth + 1)?;
            if !self.eat(b')') {
                return Err("Missing closing parenthesis".to_string());
            }
            return Ok(x);
        }
        self.skip_ws();
        let start = self.pos;
        if self.pos < self.bytes.len()
            && (self.bytes[self.pos].is_ascii_digit() || self.bytes[self.pos] == b'.')
        {
            let mut dot_count = 0usize;
            while self.pos < self.bytes.len()
                && (self.bytes[self.pos].is_ascii_digit() || self.bytes[self.pos] == b'.')
            {
                if self.bytes[self.pos] == b'.' {
                    dot_count += 1;
                    if dot_count > 1 {
                        return Err("Invalid numeric literal".to_string());
                    }
                }
                self.pos += 1;
            }
            let slice = std::str::from_utf8(&self.bytes[start..self.pos])
                .map_err(|_| "Invalid UTF-8 in number".to_string())?;
            return slice
                .parse::<f64>()
                .map_err(|_| format!("Invalid number: {slice}"));
        }
        let ch = if self.pos < self.bytes.len() {
            self.bytes[self.pos] as char
        } else {
            '\u{ffff}'
        };
        Err(format!("Unexpected character: {ch}"))
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn cosine_handles_orthogonal_and_identical() {
        assert!((cosine_similarity(&[1.0, 0.0], &[1.0, 0.0]) - 1.0).abs() < 1e-5);
        assert!(cosine_similarity(&[1.0, 0.0], &[0.0, 1.0]).abs() < 1e-5);
        assert_eq!(cosine_similarity(&[1.0], &[1.0, 2.0]), 0.0);
    }

    #[test]
    fn arithmetic_evaluates_and_guards_depth() {
        assert!((eval_arithmetic("(12 + 8) * 3").unwrap() - 60.0).abs() < 1e-6);
        assert!((eval_arithmetic("5 / 2").unwrap() - 2.5).abs() < 1e-6);
        assert!(eval_arithmetic("1 / 0").is_err());
        let deep = format!("{}1{}", "(".repeat(60), ")".repeat(60));
        assert!(eval_arithmetic(&deep).is_err());
    }
}
