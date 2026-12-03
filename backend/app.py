
from flask import Flask, request, jsonify
from openai import OpenAI
from dotenv import load_dotenv
import os
import json

load_dotenv()

app = Flask(__name__)

api_key = os.getenv("OPENAI_API_KEY")

if not api_key:
    raise RuntimeError("API key missing. Check .env file.")

client = OpenAI(api_key=api_key)


@app.route("/")
def home():
    return "BlindMate AI Server is Running!"


@app.route("/chat", methods=["POST"])
def chat():
    try:
        data = request.get_json(silent=True) or {}
        message = data.get("message", "").strip()

        if not message:
            return jsonify({"error": "Message is empty"}), 400

        response = client.responses.create(
            model="gpt-4o-mini",
            instructions="""
You are BlindMate AI, a friendly assistant for visually
impaired people.

Understand English, Urdu and Roman Urdu.
Reply in the same language as the user.
Keep replies short and natural.

Return only JSON with fields reply and action.

Allowed actions:
none, object_detection, text_reader, currency, back.

Camera/object requests: object_detection.
Read text requests: text_reader.
Pakistani currency requests: currency.
Go back requests: back.
Normal conversation: none.

Do not claim unfinished features are working.
""",
            input=message
        )

        output = response.output_text.strip()
        output = output.replace("```json", "").replace("```", "").strip()

        result = json.loads(output)

        allowed = {
            "none", "object_detection",
            "text_reader", "currency", "back"
        }

        action = result.get("action", "none")

        if action not in allowed:
            action = "none"

        return jsonify({
            "reply": str(result.get("reply", "Please try again.")),
            "action": action
        })

    except Exception:
        app.logger.exception("AI error")
        return jsonify({"error": "AI request failed"}), 500


if __name__ == "__main__":
    app.run(host="0.0.0.0", port=5000, debug=False)
