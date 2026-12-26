"""Generate an INT8 candidate without overwriting the FP32 source (ORT 1.20.1, ONNX 1.18)."""
import argparse
from collections import Counter
from pathlib import Path
import tempfile

import onnx
import onnxruntime as ort
from onnxruntime.quantization import QuantType, quantize_dynamic


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("source", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    if args.output.resolve() == args.source.resolve():
        parser.error("Choose a separate output for the quantized model.")
    with tempfile.TemporaryDirectory() as folder:
        optimized = Path(folder) / "folded.onnx"
        options = ort.SessionOptions()
        options.graph_optimization_level = ort.GraphOptimizationLevel.ORT_ENABLE_BASIC
        options.optimized_model_filepath = str(optimized)
        ort.InferenceSession(str(args.source), options, providers=["CPUExecutionProvider"])
        # Fold constant Transpose nodes before quantizing shared ALBERT weights.
        quantize_dynamic(optimized, args.output, weight_type=QuantType.QInt8,
                         op_types_to_quantize=["MatMul", "Gather", "Gemm"],
                         per_channel=True, extra_options={"MatMulConstBOnly": True})
    model = onnx.load(args.output)
    onnx.checker.check_model(model)
    ort.InferenceSession(str(args.output), providers=["CPUExecutionProvider"])
    print(Counter(node.op_type for node in model.graph.node))
    print(args.source.stat().st_size, args.output.stat().st_size)


if __name__ == "__main__":
    main()
