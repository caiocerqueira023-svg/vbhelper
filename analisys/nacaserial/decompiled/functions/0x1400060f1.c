// rea decompile_all
// name: nlohmann::json_abi_v3_12_0::detail::unescape<std::__cxx11::string>
// address: 0x1400060f1
// body: available
// range: 0x1400060f1-0x140006232 inclusive
// range: 0x1400062c7-0x1400062d0 inclusive
// non_contiguous: true
// provider: Ghidra 12.1.4 (ghidra)
// analysis_profile: 9243810d1cfdf8e0943d40cca798804e568fe6a54e11415ffbc5ac67c76b80c0
// limitations: The session serves operations only after Ghidra reports default auto-analysis complete; incomplete analysis does not expose partial results.; Ghidra Program checkpoint mode is disabled: closing discards metadata edits; original executable bytes are unchanged. For stock ELF/PE/Mach-O on Linux/macOS, set REA_GHIDRA_CHECKPOINT_DIR to a private absolute directory before starting REA (restart MCP after changing its startup environment).; Cancelling an active Ghidra request terminates its ephemeral database and discards session annotations. The selected target remains open; the next provider query imports the original artifact again.; Default-space addresses use lowercase 0x-prefixed hexadecimal; other address spaces use <percent-encoded-space>:0x<hex>.; Windows Ghidra P0 accepts native x86, x86-64, ARMNT (Thumb-2) and ARM64 PE applications and DLLs, DOS MZ images, and explicitly selected raw 6502 images; managed, hostile, sensitive, and mutable-path targets are unsupported.; The Windows bridge uses authenticated IPv4 loopback because Node path-based IPC does not expose Java AF_UNIX sockets; the endpoint file contains no bearer token.; Windows sessions require the matching packaged Windows x64 native addon, local NTFS/ReFS targets and runtimes, and Windows 10 or later. Native handles enforce path admission, private DACLs, and Job Object ownership automatically.; Pseudocode is Ghidra decompiler output, not original source and not text-equivalent to Hopper output.; External functions and functions without an analyzable body return null; other decompiler failures remain explicit.
// pseudocode: provider-specific; not original source


/* void nlohmann::json_abi_v3_12_0::detail::unescape<std::__cxx11::string >(std::__cxx11::string&)
    */

void nlohmann::json_abi_v3_12_0::detail::unescape<std::__cxx11::string>(string *param_1)

{
  string local_f8 [47];
  allocator local_c9;
  string local_c8 [47];
  allocator local_99;
  string local_98 [47];
  allocator local_69;
  string local_68 [47];
  allocator local_39;
  allocator *local_38;
  allocator *local_30;
  allocator *local_28;
  allocator *local_20;
  
  local_20 = &local_c9;
  std::__cxx11::string::string<std::allocator<char>>(local_f8,"/",&local_c9);
  local_28 = &local_99;
  std::__cxx11::string::string<std::allocator<char>>(local_c8,"~1",&local_99);
  replace_substring<std::__cxx11::string>(param_1,local_c8,local_f8);
  std::__cxx11::string::~string(local_c8);
  std::__new_allocator<char>::~__new_allocator((__new_allocator<char> *)&local_99);
  std::__cxx11::string::~string(local_f8);
  std::__new_allocator<char>::~__new_allocator((__new_allocator<char> *)&local_c9);
  local_30 = &local_69;
  std::__cxx11::string::string<std::allocator<char>>(local_98,"~",&local_69);
  local_38 = &local_39;
  std::__cxx11::string::string<std::allocator<char>>(local_68,"~0",&local_39);
  replace_substring<std::__cxx11::string>(param_1,local_68,local_98);
  std::__cxx11::string::~string(local_68);
  std::__new_allocator<char>::~__new_allocator((__new_allocator<char> *)&local_39);
  std::__cxx11::string::~string(local_98);
  std::__new_allocator<char>::~__new_allocator((__new_allocator<char> *)&local_69);
  return;
}

