#pragma once
#include <jank/runtime/object.hpp>
#include <string>

namespace just_json {
  inline jank::runtime::object_ref char_to_int(jank::runtime::object_ref c) {
    auto const &s = jank::runtime::expect_object<jank::runtime::obj::character>(c)->data;
    return jank::runtime::make_box<jank::runtime::obj::integer>((long long)(unsigned char)s[0]);
  }

  inline jank::runtime::object_ref int_to_char(jank::runtime::object_ref n) {
    long long cp = jank::runtime::expect_object<jank::runtime::obj::integer>(n)->data;
    std::string utf8;
    if (cp < 0x80) {
      utf8 += (char)cp;
    } else if (cp < 0x800) {
      utf8 += (char)(0xC0 | (cp >> 6));
      utf8 += (char)(0x80 | (cp & 0x3F));
    } else if (cp < 0x10000) {
      utf8 += (char)(0xE0 | (cp >> 12));
      utf8 += (char)(0x80 | ((cp >> 6) & 0x3F));
      utf8 += (char)(0x80 | (cp & 0x3F));
    } else {
      utf8 += (char)(0xF0 | (cp >> 18));
      utf8 += (char)(0x80 | ((cp >> 12) & 0x3F));
      utf8 += (char)(0x80 | ((cp >> 6) & 0x3F));
      utf8 += (char)(0x80 | (cp & 0x3F));
    }
    return jank::runtime::make_box<jank::runtime::obj::character>(
      jtl::immutable_string{ utf8.data(), utf8.size() });
  }
}
