#!/usr/bin/env python3
"""Expose the pinned decoder's existing last-piece log probability, not a calibrated word probability."""
from pathlib import Path
import sys
root = Path(sys.argv[1]) / "src"
def patch(file, old, new, count=1):
    p = root / file
    s = p.read_text()
    if s.count(old) != count:
        raise SystemExit(f"Unexpected pinned TinyASR source: {file}: {old[:80]!r}")
    p.write_text(s.replace(old, new))
patch("lib.rs", "    pub join: bool,\n}", "    pub join: bool,\n    pub decoder_logp: Option<f32>,\n}")
patch("session.rs", "end, join: w.join }).collect()", "end, join: w.join, decoder_logp: Some(w.lp) }).collect()")
patch("file.rs", "end, join: w.join }).collect()", "end, join: w.join, decoder_logp: Some(w.lp) }).collect()")
patch("session.rs", "end: 0.0, join: false }", "end: 0.0, join: false, decoder_logp: None }")
patch("tinypar.rs", "                    join: true,\n                });", "                    join: true,\n                    decoder_logp: None,\n                });", 2)
patch("tinypar.rs", "end: 0.1, join: false }", "end: 0.1, join: false, decoder_logp: None }")
patch("ffi.rs", '        o.push_str(if w.join { ",\\"join\\":true}" } else { "}" });', '''        if let Some(lp) = w.decoder_logp {
            if lp.is_finite() && lp <= 0.0 {
                o.push_str(",\\"decoder_logp\\":");
                push_fixed(o, lp.max(-100.0), 3);
            }
        }
        o.push_str(if w.join { ",\\"join\\":true}" } else { "}" });''')
patch("ffi.rs", "end: 1.236, join: true }", "end: 1.236, join: true, decoder_logp: None }")
