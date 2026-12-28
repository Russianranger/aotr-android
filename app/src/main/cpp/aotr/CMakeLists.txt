cmake_minimum_required(VERSION 3.22.1)

project(AotR C ASM)

# The lzma folder is an unchanged part of 7-Zip 26.06 (https://github.com/ip7z/7zip) that is in the public domain.
# Z7_LZMA_DEC_OPT leaves its innermost loop to LzmaDecOpt.S, which is written for 64-bit Arm processors.
add_library(aotr SHARED unpacker.c lzma/LzmaDec.c lzma/Lzma2Dec.c lzma/LzmaDecOpt.S)
target_compile_definitions(aotr PRIVATE Z7_LZMA_DEC_OPT)
target_compile_options(aotr PRIVATE -O2)
