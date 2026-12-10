// SPDX-License-Identifier: GPL-3.0-only
// Host-only audit of checked-in/pinned public lexicons using the shipping parser.
#include <codecvt>
#include <filesystem>
#include <iostream>
#include <locale>
#include <stdexcept>
#include "defines.h"
#include "dictionary/structure/dictionary_structure_with_buffer_policy_factory.h"
#include "dictionary/property/word_property.h"
using namespace latinime;
int main(int argc, char **argv) {
    if (argc != 2) return 2;
    auto path = argv[1];
    auto dict = DictionaryStructureWithBufferPolicyFactory::newPolicyForExistingDictFile(
        path, 0, std::filesystem::file_size(path), false);
    if (!dict || !dict->getHeaderStructurePolicy()) return 3;
    std::wstring_convert<std::codecvt_utf8<char32_t>, char32_t> utf;
    do {
        int token = 0;
        int count = 0;
        int word[MAX_WORD_LENGTH]{};
        do {
            token = dict->getNextWordAndNextToken(token, word, &count);
            if (count <= 0 || count > MAX_WORD_LENGTH) return 4;
            std::u32string text(word, word + count);
            auto property = dict->getWordProperty(CodePointArrayView(word, count));
            auto &u = property.getUnigramProperty();
            std::cout << utf.to_bytes(text) << '\t' << u.getProbability() << '\t'
                      << (u.isNotAWord() || u.isPossiblyOffensive()) << '\n';
        } while (token != 0);
    } while (false);
}
