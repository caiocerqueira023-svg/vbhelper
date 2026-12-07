// rea decompile_all
// name: generateParsedTree
// address: 0x140004a06
// body: available
// range: 0x140004a06-0x140004c74 inclusive
// range: 0x140004cdf-0x140004cef inclusive
// non_contiguous: true
// provider: Ghidra 12.1.4 (ghidra)
// analysis_profile: 9243810d1cfdf8e0943d40cca798804e568fe6a54e11415ffbc5ac67c76b80c0
// limitations: The session serves operations only after Ghidra reports default auto-analysis complete; incomplete analysis does not expose partial results.; Ghidra Program checkpoint mode is disabled: closing discards metadata edits; original executable bytes are unchanged. For stock ELF/PE/Mach-O on Linux/macOS, set REA_GHIDRA_CHECKPOINT_DIR to a private absolute directory before starting REA (restart MCP after changing its startup environment).; Cancelling an active Ghidra request terminates its ephemeral database and discards session annotations. The selected target remains open; the next provider query imports the original artifact again.; Default-space addresses use lowercase 0x-prefixed hexadecimal; other address spaces use <percent-encoded-space>:0x<hex>.; Windows Ghidra P0 accepts native x86, x86-64, ARMNT (Thumb-2) and ARM64 PE applications and DLLs, DOS MZ images, and explicitly selected raw 6502 images; managed, hostile, sensitive, and mutable-path targets are unsupported.; The Windows bridge uses authenticated IPv4 loopback because Node path-based IPC does not expose Java AF_UNIX sockets; the endpoint file contains no bearer token.; Windows sessions require the matching packaged Windows x64 native addon, local NTFS/ReFS targets and runtimes, and Windows 10 or later. Native handles enforce path admission, private DACLs, and Job Object ownership automatically.; Pseudocode is Ghidra decompiler output, not original source and not text-equivalent to Hopper output.; External functions and functions without an analyzable body return null; other decompiler failures remain explicit.
// pseudocode: provider-specific; not original source


/* generateParsedTree(nlohmann::json_abi_v3_12_0::basic_json<std::map, std::vector,
   std::__cxx11::string, bool, long long, unsigned long long, double, std::allocator,
   nlohmann::json_abi_v3_12_0::adl_serializer, std::vector<unsigned char, std::allocator<unsigned
   char> >, void>) */

DigiRomFolder * generateParsedTree(DigiRomFolder *param_1,undefined8 param_2)

{
  bool bVar1;
  basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>
  local_198 [32];
  basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>
  local_178 [32];
  string local_158 [32];
  DigiRomItem local_138 [32];
  string local_118 [32];
  vector<DigiRomItem,std::allocator<DigiRomItem>> local_f8 [32];
  vector<DigiRomFolder,std::allocator<DigiRomFolder>> local_d8 [32];
  basic_json local_b8 [80];
  string local_68 [32];
  string local_48 [32];
  basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>
  *local_28;
  undefined8 local_20;
  
  DigiRomFolder::DigiRomFolder(param_1);
  std::vector<DigiRomFolder,std::allocator<DigiRomFolder>>::vector(local_d8);
  std::vector<DigiRomItem,std::allocator<DigiRomItem>>::vector(local_f8);
  local_20 = param_2;
  nlohmann::json_abi_v3_12_0::
  basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>
  ::begin(local_198);
  nlohmann::json_abi_v3_12_0::
  basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>
  ::end(local_178);
  while( true ) {
    bVar1 = nlohmann::json_abi_v3_12_0::detail::
            iter_impl<nlohmann::json_abi_v3_12_0::basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>const>
            ::operator!=((iter_impl<nlohmann::json_abi_v3_12_0::basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>const>
                          *)local_198,local_178);
    if (!bVar1) break;
    local_28 = (basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>
                *)nlohmann::json_abi_v3_12_0::detail::
                  iter_impl<nlohmann::json_abi_v3_12_0::basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>const>
                  ::operator*((iter_impl<nlohmann::json_abi_v3_12_0::basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>const>
                               *)local_198);
    nlohmann::json_abi_v3_12_0::
    basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>
    ::at<char_const(&)[5],0>(local_28,"type");
    nlohmann::json_abi_v3_12_0::
    basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>
    ::get<std::__cxx11::string,std::__cxx11::string>();
    bVar1 = std::operator==(local_158,"folder");
    if (bVar1) {
      parseFolder(local_b8);
      std::vector<DigiRomFolder,std::allocator<DigiRomFolder>>::push_back
                (local_d8,(DigiRomFolder *)local_b8);
      DigiRomFolder::~DigiRomFolder((DigiRomFolder *)local_b8);
    }
    else {
      bVar1 = std::operator==(local_158,"rom");
      if (bVar1) {
        DigiRomItem::DigiRomItem(local_138);
        nlohmann::json_abi_v3_12_0::
        basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>
        ::at<char_const(&)[5],0>(local_28,"name");
        nlohmann::json_abi_v3_12_0::
        basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>
        ::get<std::__cxx11::string,std::__cxx11::string>();
        std::__cxx11::string::operator=((string *)local_138,local_68);
        std::__cxx11::string::~string(local_68);
        nlohmann::json_abi_v3_12_0::
        basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>
        ::at<char_const(&)[9],0>(local_28,"contents");
        nlohmann::json_abi_v3_12_0::
        basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>
        ::get<std::__cxx11::string,std::__cxx11::string>();
        std::__cxx11::string::operator=(local_118,local_48);
        std::__cxx11::string::~string(local_48);
        std::vector<DigiRomItem,std::allocator<DigiRomItem>>::push_back(local_f8,local_138);
        DigiRomItem::~DigiRomItem(local_138);
      }
    }
    std::__cxx11::string::~string(local_158);
    nlohmann::json_abi_v3_12_0::detail::
    iter_impl<nlohmann::json_abi_v3_12_0::basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>const>
    ::operator++((iter_impl<nlohmann::json_abi_v3_12_0::basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>const>
                  *)local_198);
  }
  std::vector<DigiRomItem,std::allocator<DigiRomItem>>::operator=
            ((vector<DigiRomItem,std::allocator<DigiRomItem>> *)(param_1 + 0x38),(vector *)local_f8)
  ;
  std::vector<DigiRomFolder,std::allocator<DigiRomFolder>>::operator=
            ((vector<DigiRomFolder,std::allocator<DigiRomFolder>> *)(param_1 + 0x20),
             (vector *)local_d8);
  std::__cxx11::string::operator=((string *)param_1,"Root");
  std::vector<DigiRomItem,std::allocator<DigiRomItem>>::~vector(local_f8);
  std::vector<DigiRomFolder,std::allocator<DigiRomFolder>>::~vector(local_d8);
  return param_1;
}

