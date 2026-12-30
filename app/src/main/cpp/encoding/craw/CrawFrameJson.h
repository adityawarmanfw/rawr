#pragma once

#include <cstdio>
#include <stdexcept>
#include <string>
#include <string_view>

// The two JSON string operations the dump needs: its frame JSON carries the canonical per-frame TSV as one string.
// Writer and replay reader share this file.
namespace rawrcam::encoding::craw {

inline constexpr std::string_view kBundleIndexKey = "rawr_bundle_index";
inline constexpr std::string_view kMetadataTsvKey = "rawr_metadata";

inline std::string jsonQuoted(std::string_view text) {
    std::string out = "\"";
    for (const char c : text) {
        if (c == '"' || c == '\\') {
            out += '\\';
            out += c;
        } else if (c == '\n') {
            out += "\\n";
        } else if (c == '\t') {
            out += "\\t";
        } else if (static_cast<unsigned char>(c) < 0x20u) {
            char escaped[8];
            std::snprintf(escaped, sizeof escaped, "\\u%04x", c);
            out += escaped;
        } else {
            out += c;
        }
    }
    out += '"';
    return out;
}

// The value of `"key":"..."` in JSON written by jsonQuoted. Throws std::runtime_error when absent or unterminated.
inline std::string jsonStringMember(std::string_view json, std::string_view key) {
    const std::string opening = '"' + std::string(key) + "\":\"";
    auto at = json.find(opening);
    if (at == std::string_view::npos) throw std::runtime_error("craw frame metadata lacks " + std::string(key));
    std::string out;
    for (at += opening.size(); at < json.size(); ++at) {
        const char c = json[at];
        if (c == '"') return out;
        if (c != '\\') {
            out += c;
            continue;
        }
        if (++at >= json.size()) break;
        const char escaped = json[at];
        if (escaped == 'n') {
            out += '\n';
        } else if (escaped == 't') {
            out += '\t';
        } else if (escaped == 'u' && at + 4 < json.size()) {
            out += static_cast<char>(std::stoi(std::string(json.substr(at + 1, 4)), nullptr, 16));
            at += 4;
        } else {
            out += escaped;
        }
    }
    throw std::runtime_error("craw frame metadata string is unterminated");
}

}  // namespace rawrcam::encoding::craw
