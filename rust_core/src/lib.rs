use jni::objects::{JByteArray, JClass, JString};
use jni::sys::{jlong, jstring};
use jni::JNIEnv;

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct SrtCue {
    pub index: u32,
    pub start_ms: i64,
    pub end_ms: i64,
    pub text: String,
}

// ============================================================================
// Pure Rust Core Logic (Unit-testable without JNI)
// ============================================================================

pub fn engine_info_text() -> String {
    format!(
        "RustPlay Core v1.0.0 (Rust Native / {})",
        std::env::consts::ARCH
    )
}

pub fn format_duration_ms(ms: i64) -> String {
    if ms <= 0 {
        return "00:00".to_string();
    }
    let total_secs = ms / 1000;
    let hours = total_secs / 3600;
    let minutes = (total_secs % 3600) / 60;
    let seconds = total_secs % 60;

    if hours > 0 {
        format!("{:02}:{:02}:{:02}", hours, minutes, seconds)
    } else {
        format!("{:02}:{:02}", minutes, seconds)
    }
}

pub fn format_file_size_bytes(bytes: i64) -> String {
    if bytes <= 0 {
        return "0 B".to_string();
    }
    const KB: f64 = 1024.0;
    const MB: f64 = KB * 1024.0;
    const GB: f64 = MB * 1024.0;

    let b = bytes as f64;
    if b >= GB {
        format!("{:.2} GB", b / GB)
    } else if b >= MB {
        format!("{:.1} MB", b / MB)
    } else if b >= KB {
        format!("{:.1} KB", b / KB)
    } else {
        format!("{} B", bytes)
    }
}

fn format_hex_preview(data: &[u8], limit: usize) -> String {
    data.iter()
        .take(limit)
        .map(|b| format!("{:02X}", b))
        .collect::<Vec<_>>()
        .join(" ")
}

fn find_subslice(haystack: &[u8], needle: &[u8]) -> Option<usize> {
    if needle.is_empty() || needle.len() > haystack.len() {
        return None;
    }
    haystack.windows(needle.len()).position(|w| w == needle)
}

pub fn analyze_header_bytes(bytes: &[u8]) -> String {
    if bytes.len() < 12 {
        return "Insufficient header data (< 12 bytes).".to_string();
    }

    let hex_sig = format_hex_preview(bytes, 16);
    let mut lines: Vec<String> = Vec::new();
    lines.push(format!("Engine: {}", engine_info_text()));
    lines.push(format!("Sampled Bytes: {}", bytes.len()));
    lines.push(format!("Hex Signature: {}", hex_sig));
    lines.push(String::new());

    // 1. ISO Base Media File Format (MP4 / MOV / M4V / 3GP)
    if &bytes[4..8] == b"ftyp" {
        let major_brand = String::from_utf8_lossy(&bytes[8..12]).to_string();
        let container = match major_brand.trim() {
            "qt" => "QuickTime Movie (MOV)",
            "M4V" | "m4v" => "MPEG-4 Video (M4V)",
            "3gp4" | "3gp5" | "3gp6" => "3GPP Mobile Video (3GP)",
            _ => "ISO Base Media / MP4 Container",
        };

        let box_size = u32::from_be_bytes([bytes[0], bytes[1], bytes[2], bytes[3]]) as usize;
        let minor_ver = if bytes.len() >= 16 {
            u32::from_be_bytes([bytes[12], bytes[13], bytes[14], bytes[15]])
        } else {
            0
        };

        let mut compat_brands = Vec::new();
        let ftyp_end = box_size.min(bytes.len());
        let mut idx = 16;
        while idx + 4 <= ftyp_end {
            let brand = String::from_utf8_lossy(&bytes[idx..idx + 4])
                .trim()
                .to_string();
            if !brand.is_empty() && brand.is_ascii() {
                compat_brands.push(brand);
            }
            idx += 4;
        }

        let moov_pos = find_subslice(bytes, b"moov");
        let mdat_pos = find_subslice(bytes, b"mdat");
        let fast_start = match (moov_pos, mdat_pos) {
            (Some(moov), Some(mdat)) if moov < mdat => "Yes (moov precedes mdat — streaming ready)",
            (Some(_), None) => "Yes (moov found near header)",
            (None, Some(_)) => "No (mdat appears first — moov likely at end of file)",
            _ => "Indeterminate within sampled header",
        };

        let codec_hint = if find_subslice(bytes, b"avc1").is_some() {
            "H.264 / AVC (avc1 detected)"
        } else if find_subslice(bytes, b"hvc1").is_some() || find_subslice(bytes, b"hev1").is_some()
        {
            "H.265 / HEVC detected"
        } else if find_subslice(bytes, b"av01").is_some() {
            "AV1 (av01 detected)"
        } else if find_subslice(bytes, b"vp09").is_some() {
            "VP9 (vp09 detected)"
        } else {
            "Inside moov atom (beyond header or standard)"
        };

        lines.push(format!("Container: {}", container));
        lines.push(format!("Major Brand: {} (minor v{})", major_brand.trim(), minor_ver));
        if !compat_brands.is_empty() {
            lines.push(format!("Compatible Brands: {}", compat_brands.join(", ")));
        }
        lines.push(format!("Fast-Start: {}", fast_start));
        lines.push(format!("Codec Hint: {}", codec_hint));
    }
    // 2. Matroska / WebM (EBML magic: 1A 45 DF A3)
    else if bytes.starts_with(&[0x1A, 0x45, 0xDF, 0xA3]) {
        let doc_type = if find_subslice(bytes, b"webm").is_some() {
            "WebM (EBML / Matroska Subset)"
        } else if find_subslice(bytes, b"matroska").is_some() {
            "Matroska Video (MKV / EBML)"
        } else {
            "EBML Media Container (MKV/WebM)"
        };

        let mut tracks = Vec::new();
        if find_subslice(bytes, b"V_MPEG4/ISO/AVC").is_some() {
            tracks.push("H.264/AVC");
        }
        if find_subslice(bytes, b"V_MPEGH/ISO/HEVC").is_some() {
            tracks.push("H.265/HEVC");
        }
        if find_subslice(bytes, b"V_VP9").is_some() {
            tracks.push("VP9");
        }
        if find_subslice(bytes, b"V_AV1").is_some() {
            tracks.push("AV1");
        }
        if find_subslice(bytes, b"A_AAC").is_some() {
            tracks.push("AAC Audio");
        }
        if find_subslice(bytes, b"A_OPUS").is_some() {
            tracks.push("Opus Audio");
        }

        lines.push(format!("Container: {}", doc_type));
        lines.push("Magic: 1A 45 DF A3 (Valid EBML Header)".to_string());
        if !tracks.is_empty() {
            lines.push(format!("Detected Codecs: {}", tracks.join(", ")));
        } else {
            lines.push("Detected Codecs: Track table located further in stream".to_string());
        }
    }
    // 3. AVI (RIFF....AVI )
    else if &bytes[0..4] == b"RIFF" && &bytes[8..12] == b"AVI " {
        let riff_size = u32::from_le_bytes([bytes[4], bytes[5], bytes[6], bytes[7]]);
        lines.push("Container: Audio Video Interleave (AVI / RIFF)".to_string());
        lines.push(format!("RIFF Chunk Size: {}", format_file_size_bytes(riff_size as i64)));
        if find_subslice(bytes, b"avih").is_some() {
            lines.push("Main Header: avih chunk present".to_string());
        }
    }
    // 4. Flash Video (FLV)
    else if &bytes[0..3] == b"FLV" {
        let version = bytes[3];
        let flags = bytes[4];
        let has_video = (flags & 0x01) != 0;
        let has_audio = (flags & 0x04) != 0;
        lines.push(format!("Container: Flash Video (FLV v{})", version));
        lines.push(format!("Video Stream: {}", if has_video { "Present" } else { "No" }));
        lines.push(format!("Audio Stream: {}", if has_audio { "Present" } else { "No" }));
    }
    // 5. MPEG Transport Stream (MPEG-TS)
    else if bytes[0] == 0x47 && (bytes.len() < 189 || bytes[188] == 0x47) {
        lines.push("Container: MPEG Transport Stream (MPEG-TS)".to_string());
        lines.push("Packet Sync: 0x47 (188-byte packet alignment)".to_string());
    }
    // 6. OGG / OGV
    else if &bytes[0..4] == b"OggS" {
        lines.push("Container: Ogg Multimedia (OGG / OGV)".to_string());
    }
    // 7. ASF / WMV
    else if bytes.starts_with(&[0x30, 0x26, 0xB2, 0x75, 0x8E, 0x66, 0xCF, 0x11]) {
        lines.push("Container: Advanced Systems Format (WMV / ASF)".to_string());
    } else {
        lines.push("Container: Unknown or Unrecognized Binary Format".to_string());
    }

    lines.join("\n")
}

fn parse_srt_timestamp(raw: &str) -> Option<i64> {
    let clean = raw.trim().replace(',', ".");
    let parts: Vec<&str> = clean.split(':').collect();
    if parts.len() != 3 {
        return None;
    }
    let hours: i64 = parts[0].trim().parse().ok()?;
    let minutes: i64 = parts[1].trim().parse().ok()?;
    let sec_parts: Vec<&str> = parts[2].split('.').collect();
    let seconds: i64 = sec_parts[0].trim().parse().ok()?;
    let millis: i64 = if sec_parts.len() > 1 {
        let mut ms_str = sec_parts[1].trim().to_string();
        while ms_str.len() < 3 {
            ms_str.push('0');
        }
        ms_str[..3].parse().ok()?
    } else {
        0
    };
    Some((((hours * 60) + minutes) * 60 + seconds) * 1000 + millis)
}

pub fn parse_srt_cues(content: &str) -> Vec<SrtCue> {
    let normalized = content
        .trim_start_matches('\u{feff}')
        .replace("\r\n", "\n")
        .replace('\r', "\n");

    let mut cues = Vec::new();
    let mut auto_index: u32 = 1;

    for block in normalized.split("\n\n") {
        let lines: Vec<&str> = block
            .lines()
            .map(|l| l.trim())
            .filter(|l| !l.is_empty())
            .collect();
        if lines.is_empty() {
            continue;
        }

        let time_line_idx = match lines.iter().position(|l| l.contains("-->")) {
            Some(i) => i,
            None => continue,
        };

        let index = if time_line_idx > 0 {
            lines[0].parse::<u32>().unwrap_or(auto_index)
        } else {
            auto_index
        };

        let time_parts: Vec<&str> = lines[time_line_idx].split("-->").collect();
        if time_parts.len() != 2 {
            continue;
        }

        let start_ms = match parse_srt_timestamp(time_parts[0]) {
            Some(v) => v,
            None => continue,
        };
        let end_token = time_parts[1].split_whitespace().next().unwrap_or("");
        let end_ms = match parse_srt_timestamp(end_token) {
            Some(v) => v,
            None => continue,
        };

        if time_line_idx + 1 >= lines.len() {
            continue;
        }
        let text = lines[time_line_idx + 1..].join("\n");
        cues.push(SrtCue {
            index,
            start_ms,
            end_ms,
            text,
        });
        auto_index += 1;
    }

    cues
}

pub fn summarize_srt(content: &str) -> String {
    let cues = parse_srt_cues(content);
    if cues.is_empty() {
        return "No valid SRT subtitle cues found.".to_string();
    }
    let first_start = cues.first().map(|c| c.start_ms).unwrap_or(0);
    let last_end = cues.last().map(|c| c.end_ms).unwrap_or(0);
    format!(
        "Loaded {} cues ({} → {})",
        cues.len(),
        format_duration_ms(first_start),
        format_duration_ms(last_end)
    )
}

pub fn find_subtitle_at(content: &str, position_ms: i64, offset_ms: i64) -> String {
    let adjusted_pos = position_ms - offset_ms;
    let cues = parse_srt_cues(content);
    let active: Vec<String> = cues
        .into_iter()
        .filter(|c| adjusted_pos >= c.start_ms && adjusted_pos <= c.end_ms)
        .map(|c| c.text)
        .collect();
    active.join("\n")
}

// ============================================================================
// JNI Bindings for com.rustplay.video.RustCore
// ============================================================================

fn to_jstring(env: &JNIEnv, value: String) -> jstring {
    env.new_string(value)
        .expect("Failed to create Java string")
        .into_raw()
}

#[no_mangle]
pub extern "system" fn Java_com_rustplay_video_RustCore_getEngineInfo<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jstring {
    to_jstring(&env, engine_info_text())
}

#[no_mangle]
pub extern "system" fn Java_com_rustplay_video_RustCore_formatDuration<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    milliseconds: jlong,
) -> jstring {
    to_jstring(&env, format_duration_ms(milliseconds))
}

#[no_mangle]
pub extern "system" fn Java_com_rustplay_video_RustCore_formatFileSize<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    bytes: jlong,
) -> jstring {
    to_jstring(&env, format_file_size_bytes(bytes))
}

#[no_mangle]
pub extern "system" fn Java_com_rustplay_video_RustCore_analyzeVideoHeader<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    header_bytes: JByteArray<'local>,
) -> jstring {
    let report = match env.convert_byte_array(header_bytes) {
        Ok(bytes) => analyze_header_bytes(&bytes),
        Err(err) => format!("Failed to read byte array in Rust: {}", err),
    };
    to_jstring(&env, report)
}

#[no_mangle]
pub extern "system" fn Java_com_rustplay_video_RustCore_parseSrtSubtitles<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    srt_content: JString<'local>,
) -> jstring {
    let text: String = env
        .get_string(&srt_content)
        .map(Into::into)
        .unwrap_or_default();
    let summary = summarize_srt(&text);
    to_jstring(&env, summary)
}

#[no_mangle]
pub extern "system" fn Java_com_rustplay_video_RustCore_findSubtitleAtTime<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    srt_content: JString<'local>,
    position_ms: jlong,
    offset_ms: jlong,
) -> jstring {
    let text: String = env
        .get_string(&srt_content)
        .map(Into::into)
        .unwrap_or_default();
    let active = find_subtitle_at(&text, position_ms, offset_ms);
    to_jstring(&env, active)
}

// ============================================================================
// Unit Tests
// ============================================================================

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_duration_formatting() {
        assert_eq!(format_duration_ms(0), "00:00");
        assert_eq!(format_duration_ms(65_000), "01:05");
        assert_eq!(format_duration_ms(3_661_000), "01:01:01");
    }

    #[test]
    fn test_file_size_formatting() {
        assert_eq!(format_file_size_bytes(512), "512 B");
        assert_eq!(format_file_size_bytes(2048), "2.0 KB");
        assert_eq!(format_file_size_bytes(5 * 1024 * 1024), "5.0 MB");
    }

    #[test]
    fn test_mp4_header_analysis() {
        let mut fake_mp4 = vec![
            0x00, 0x00, 0x00, 0x18, b'f', b't', b'y', b'p', b'm', b'p', b'4', b'2', 0x00, 0x00,
            0x00, 0x00, b'i', b's', b'o', b'm', b'm', b'p', b'4', b'2',
        ];
        fake_mp4.extend_from_slice(b"moov....avc1....mdat");
        let report = analyze_header_bytes(&fake_mp4);
        assert!(report.contains("MP4 Container"));
        assert!(report.contains("mp42"));
        assert!(report.contains("Fast-Start: Yes"));
        assert!(report.contains("H.264 / AVC"));
    }

    #[test]
    fn test_mkv_header_analysis() {
        let mut fake_mkv = vec![0x1A, 0x45, 0xDF, 0xA3, 0x9F, 0x42, 0x86, 0x81, 0x01, 0x42, 0x82, 0x88];
        fake_mkv.extend_from_slice(b"matroska....V_MPEG4/ISO/AVC");
        let report = analyze_header_bytes(&fake_mkv);
        assert!(report.contains("Matroska Video"));
        assert!(report.contains("H.264/AVC"));
    }

    #[test]
    fn test_srt_parsing_and_sync() {
        let sample = "1\n00:00:01,000 --> 00:00:04,500\nWelcome to RustPlay!\n\n2\n00:00:05,000 --> 00:00:08,000\nPowered by Rust & Media3\n";
        let cues = parse_srt_cues(sample);
        assert_eq!(cues.len(), 2);
        assert_eq!(find_subtitle_at(sample, 2000, 0), "Welcome to RustPlay!");
        assert_eq!(find_subtitle_at(sample, 6000, 1000), "Powered by Rust & Media3");
        assert_eq!(find_subtitle_at(sample, 4700, 0), "");
    }
}
