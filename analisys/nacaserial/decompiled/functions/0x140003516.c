// rea decompile_all
// name: getSerialWindows[abi:cxx11]
// address: 0x140003516
// body: available
// range: 0x140003516-0x14000369b inclusive
// range: 0x1400036e7-0x1400036f7 inclusive
// non_contiguous: true
// provider: Ghidra 12.1.4 (ghidra)
// analysis_profile: 9243810d1cfdf8e0943d40cca798804e568fe6a54e11415ffbc5ac67c76b80c0
// limitations: The session serves operations only after Ghidra reports default auto-analysis complete; incomplete analysis does not expose partial results.; Ghidra Program checkpoint mode is disabled: closing discards metadata edits; original executable bytes are unchanged. For stock ELF/PE/Mach-O on Linux/macOS, set REA_GHIDRA_CHECKPOINT_DIR to a private absolute directory before starting REA (restart MCP after changing its startup environment).; Cancelling an active Ghidra request terminates its ephemeral database and discards session annotations. The selected target remains open; the next provider query imports the original artifact again.; Default-space addresses use lowercase 0x-prefixed hexadecimal; other address spaces use <percent-encoded-space>:0x<hex>.; Windows Ghidra P0 accepts native x86, x86-64, ARMNT (Thumb-2) and ARM64 PE applications and DLLs, DOS MZ images, and explicitly selected raw 6502 images; managed, hostile, sensitive, and mutable-path targets are unsupported.; The Windows bridge uses authenticated IPv4 loopback because Node path-based IPC does not expose Java AF_UNIX sockets; the endpoint file contains no bearer token.; Windows sessions require the matching packaged Windows x64 native addon, local NTFS/ReFS targets and runtimes, and Windows 10 or later. Native handles enforce path admission, private DACLs, and Job Object ownership automatically.; Pseudocode is Ghidra decompiler output, not original source and not text-equivalent to Hopper output.; External functions and functions without an analyzable body return null; other decompiler failures remain explicit.
// pseudocode: provider-specific; not original source


/* WARNING: Unknown calling convention -- yet parameter storage is locked */
/* getSerialWindows[abi:cxx11]() */

list<std::__cxx11::string,std::allocator<std::__cxx11::string>> * getSerialWindows_abi_cxx11_(void)

{
  char cVar1;
  undefined8 uVar2;
  ostream *poVar3;
  list<std::__cxx11::string,std::allocator<std::__cxx11::string>> *in_RCX;
  int local_16c;
  string local_168 [32];
  serialib local_148 [48];
  basic_format<char,std::char_traits<char>,std::allocator<char>> local_118 [224];
  basic_format local_38 [40];
  
  *(undefined1 (*) [16])in_RCX = (undefined1  [16])0x0;
  *(undefined8 *)(in_RCX + 0x10) = 0;
  std::__cxx11::list<std::__cxx11::string,std::allocator<std::__cxx11::string>>::list(in_RCX);
  boost::basic_format<char,std::char_traits<char>,std::allocator<char>>::basic_format
            (local_118,"COM%d");
  serialib::serialib(local_148);
  std::__cxx11::string::string(local_168);
  for (local_16c = 1; local_16c < 99; local_16c = local_16c + 1) {
    boost::basic_format<char,std::char_traits<char>,std::allocator<char>>::operator%
              (local_118,&local_16c);
    boost::str<char,std::char_traits<char>,std::allocator<char>>(local_38);
    std::__cxx11::string::operator=(local_168,(string *)local_38);
    std::__cxx11::string::~string((string *)local_38);
    uVar2 = std::__cxx11::string::c_str(local_168);
    cVar1 = serialib::openDevice(local_148,uVar2,0x2580,3,0,0);
    if (cVar1 == '\x01') {
      poVar3 = std::operator<<((ostream *)&std::cout,"Device detected over at ");
      poVar3 = std::operator<<(poVar3,local_168);
      std::ostream::operator<<(poVar3,std::endl<char,std::char_traits<char>>);
      std::__cxx11::list<std::__cxx11::string,std::allocator<std::__cxx11::string>>::push_back
                (in_RCX,local_168);
      serialib::closeDevice(local_148);
    }
  }
  std::__cxx11::string::~string(local_168);
  serialib::~serialib(local_148);
  boost::basic_format<char,std::char_traits<char>,std::allocator<char>>::~basic_format(local_118);
  return in_RCX;
}

