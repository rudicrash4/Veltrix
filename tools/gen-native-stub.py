"""Writes a Java class with the same native methods as the Kotlin `object` NativeCore."""
import re
import sys

TYPES = {'ByteArray': 'byte[]', 'IntArray': 'int[]', 'FloatArray': 'float[]', 'Array<ByteArray>': 'byte[][]',
         'Int': 'int', 'Long': 'long', 'Float': 'float', 'Boolean': 'boolean', 'String': 'String', '': 'void'}
source = open(sys.argv[1]).read()
methods = []
for name, args, ret in re.findall(r'external fun (\w+)\((.*?)\)(?:: ([\w<>]+)\??)?', source):
    pairs = [a.split(':') for a in args.split(',') if a.strip()]
    params = ", ".join(f"{TYPES[t.strip()]} {n.strip()}" for n, t in pairs)
    methods.append(f"  public native {TYPES[ret]} {name}({params});")
print("package id.veltrix.app.core;\npublic class NativeCore {\n" + "\n".join(methods) + "\n}")
