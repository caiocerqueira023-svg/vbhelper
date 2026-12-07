// rea decompile_all
// name: QObject::connect<void(QAbstractButton::*)(bool),SerialDropdownWindow::SerialDropdownWindow(QWidget*,serialib*)::{lambda()#1}>
// address: 0x140002073
// body: available
// range: 0x140002073-0x14000216c inclusive
// range: 0x14000218e-0x14000219d inclusive
// non_contiguous: true
// provider: Ghidra 12.1.4 (ghidra)
// analysis_profile: 9243810d1cfdf8e0943d40cca798804e568fe6a54e11415ffbc5ac67c76b80c0
// limitations: The session serves operations only after Ghidra reports default auto-analysis complete; incomplete analysis does not expose partial results.; Ghidra Program checkpoint mode is disabled: closing discards metadata edits; original executable bytes are unchanged. For stock ELF/PE/Mach-O on Linux/macOS, set REA_GHIDRA_CHECKPOINT_DIR to a private absolute directory before starting REA (restart MCP after changing its startup environment).; Cancelling an active Ghidra request terminates its ephemeral database and discards session annotations. The selected target remains open; the next provider query imports the original artifact again.; Default-space addresses use lowercase 0x-prefixed hexadecimal; other address spaces use <percent-encoded-space>:0x<hex>.; Windows Ghidra P0 accepts native x86, x86-64, ARMNT (Thumb-2) and ARM64 PE applications and DLLs, DOS MZ images, and explicitly selected raw 6502 images; managed, hostile, sensitive, and mutable-path targets are unsupported.; The Windows bridge uses authenticated IPv4 loopback because Node path-based IPC does not expose Java AF_UNIX sockets; the endpoint file contains no bearer token.; Windows sessions require the matching packaged Windows x64 native addon, local NTFS/ReFS targets and runtimes, and Windows 10 or later. Native handles enforce path admission, private DACLs, and Job Object ownership automatically.; Pseudocode is Ghidra decompiler output, not original source and not text-equivalent to Hopper output.; External functions and functions without an analyzable body return null; other decompiler failures remain explicit.
// pseudocode: provider-specific; not original source


/* WARNING: Removing unreachable block (ram,0x00014000215d) */
/* std::enable_if<QtPrivate::FunctionPointer<SerialDropdownWindow::SerialDropdownWindow(QWidget*,
   serialib*)::{lambda()#1}>::ArgumentCount==(-1), QMetaObject::Connection>::type
   QObject::connect<void (QAbstractButton::*)(bool),
   SerialDropdownWindow::SerialDropdownWindow(QWidget*,
   serialib*)::{lambda()#1}>(QtPrivate::FunctionPointer<void (QAbstractButton::*)(bool)>::Object
   const*, void (QAbstractButton::*)(bool), QObject const*,
   SerialDropdownWindow::SerialDropdownWindow(QWidget*, serialib*)::{lambda()#1},
   Qt::ConnectionType) */

QObject * __thiscall
QObject::
connect<void(QAbstractButton::*)(bool),SerialDropdownWindow::SerialDropdownWindow(QWidget*,serialib*)::_lambda()_1_>
          (QObject *this,undefined8 param_1,undefined8 *param_2,undefined8 param_3,
          undefined8 *param_5,int param_6)

{
  QFunctorSlotObject<SerialDropdownWindow::SerialDropdownWindow(QWidget*,serialib*)::_lambda()_1_,0,QtPrivate::List<>,void>
  *pQVar1;
  undefined8 local_68;
  undefined8 local_60;
  undefined8 local_58;
  undefined8 local_50;
  undefined8 local_48;
  undefined8 local_40;
  undefined4 local_38;
  undefined4 local_34;
  undefined8 local_30;
  
  local_48 = *param_2;
  local_40 = param_2[1];
  local_58 = *param_5;
  local_50 = param_5[1];
  local_34 = 0;
  local_38 = 0;
  local_30 = 0;
  if ((param_6 == 2) || (param_6 == 3)) {
    local_30 = QtPrivate::ConnectionTypes<QtPrivate::List<bool>,true>::types();
  }
  pQVar1 = operator_new(0x20);
  local_68 = local_58;
  local_60 = local_50;
  QtPrivate::
  QFunctorSlotObject<SerialDropdownWindow::SerialDropdownWindow(QWidget*,serialib*)::{lambda()#1},0,QtPrivate::List<>,void>
  ::QFunctorSlotObject(pQVar1,&local_68);
  connectImpl(this,param_1,&local_48,param_3,0,pQVar1,param_6,local_30,
              &QAbstractButton::staticMetaObject);
  return this;
}

